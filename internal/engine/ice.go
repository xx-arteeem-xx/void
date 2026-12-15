package engine

import (
	"context"
	"encoding/hex"
	"net"
	"time"

	"github.com/pion/ice/v4"
	"github.com/pion/stun/v4"
	"github.com/quic-go/quic-go"
	"github.com/xx-arteeem-xx/void/internal/protocol"
)

// ICE supplies connected datagrams. QUIC supplies authenticated, reliable streams.
type packets struct {
	*ice.Conn
	remote net.Addr
}
type quicStream struct{ *quic.Stream }

func (s quicStream) Close() error {
	// Each direction has an explicit length. Release both halves after its receipt.
	s.CancelRead(0)
	return s.Stream.Close()
}

func (p *packets) ReadFrom(b []byte) (int, net.Addr, error) {
	n, err := p.Read(b)
	return n, p.remote, err
}
func (p *packets) WriteTo(b []byte, _ net.Addr) (int, error) { return p.Write(b) }

type negotiation struct {
	session string
	relay   bool
	agent   *ice.Agent
	cancel  context.CancelFunc
	answer  chan protocol.Signal
}

func (e *Engine) onSignal(s protocol.Signal) {
	switch s.T {
	case "wake":
		if e.id < s.From {
			e.beginICE(s.From, s, false)
		}
	case "offer":
		if e.id > s.From && validID.MatchString(s.Session) && s.Ufrag != "" && s.Pass != "" {
			e.beginICE(s.From, s, s.Relay)
		}
	case "answer", "candidate":
		e.mu.Lock()
		n := e.ice[s.From]
		e.mu.Unlock()
		if n == nil || n.session != s.Session {
			return
		}
		if s.T == "answer" {
			select {
			case n.answer <- s:
			default:
			}
			return
		}
		if c, err := ice.UnmarshalCandidate(s.Candidate); err == nil && (c.Type() == ice.CandidateTypeRelay) == n.relay {
			n.agent.AddRemoteCandidate(c)
		}
	}
}

// Only the controlling peer starts a second, TURN-only round. The direct
// offer never allocates a relay, even when automatic fallback is enabled.
func (e *Engine) beginICE(peer string, signal protocol.Signal, relay bool) {
	e.mu.Lock()
	session, user, pass := signal.Session, signal.Ufrag, signal.Pass
	server := signal.T == "offer"
	allow := e.cfg.Relay && e.turnUser != "" && e.turnPass != ""
	if e.cfg.Local || e.ws == nil || (relay && !allow) {
		e.mu.Unlock()
		return
	}
	if prev := e.ice[peer]; prev != nil {
		if !server || prev.session == session {
			e.mu.Unlock()
			return
		}
		// A fresh offer supersedes an unfinished negotiation on the old path.
		prev.cancel()
		delete(e.ice, peer)
	}
	if old := e.links[peer]; old != nil {
		if !server && signal.T != "wake" {
			e.mu.Unlock()
			return
		}
		// The remote side has moved networks. Our QUIC socket may still look alive.
		delete(e.links, peer)
		delete(e.lan, peer)
		e.start(old.stop)
	}
	networkID := e.networkID
	inv, _ := protocol.ParseInvite(e.cfg.Invite)
	if !server {
		session = protocol.Token(16)
	}
	uri, err := stun.ParseURI("stun:" + inv.Host)
	if err != nil {
		e.mu.Unlock()
		return
	}
	keepalive, disconnected := 12*time.Second, 32*time.Second
	cfg := &ice.AgentConfig{
		Urls:              []*stun.URI{uri},
		NetworkTypes:      []ice.NetworkType{ice.NetworkTypeUDP4, ice.NetworkTypeUDP6},
		MulticastDNSMode:  ice.MulticastDNSModeDisabled,
		CandidateTypes:    []ice.CandidateType{ice.CandidateTypeHost, ice.CandidateTypeServerReflexive},
		KeepaliveInterval: &keepalive, DisconnectedTimeout: &disconnected,
	}
	if relay {
		t, x := stun.ParseURI("turn:" + inv.Host + "?transport=udp")
		if x != nil {
			e.mu.Unlock()
			return
		}
		t.Username, t.Password = e.turnUser, e.turnPass
		cfg.CandidateTypes = []ice.CandidateType{ice.CandidateTypeRelay}
		cfg.Urls = []*stun.URI{t}
		immediate := time.Duration(0)
		cfg.RelayAcceptanceMinWait = &immediate
	}
	a, err := ice.NewAgent(cfg)
	if err != nil {
		e.mu.Unlock()
		return
	}
	timeout := 10 * time.Second
	if !server && !relay && allow {
		timeout = 5 * time.Second
	}
	ctx, cancel := context.WithTimeout(e.ctx, timeout)
	n := &negotiation{session: session, relay: relay, agent: a, cancel: cancel, answer: make(chan protocol.Signal, 1)}
	e.ice[peer] = n
	e.mu.Unlock()
	e.start(func() {
		owned, retryRelay := true, false
		defer func() {
			cancel()
			if owned {
				a.Close()
			}
			e.mu.Lock()
			current := e.ice[peer] == n
			if current {
				delete(e.ice, peer)
			}
			e.mu.Unlock()
			if current && owned && retryRelay && e.ctx.Err() == nil {
				e.beginICE(peer, protocol.Signal{}, true)
			}
		}()
		a.OnCandidate(func(c ice.Candidate) {
			if c != nil && ctx.Err() == nil {
				e.send(protocol.Signal{T: "candidate", To: peer, Session: session, Candidate: c.Marshal()})
			}
		})
		lu, lp, err := a.GetLocalUserCredentials()
		if err != nil {
			return
		}
		kind := "offer"
		if server {
			kind = "answer"
		}
		if err = e.send(protocol.Signal{T: kind, To: peer, Session: session, Ufrag: lu, Pass: lp, Relay: relay || (server && allow)}); err != nil {
			return
		}
		if err = a.GatherCandidates(); err != nil {
			return
		}
		var conn *ice.Conn
		if server {
			conn, err = a.Accept(ctx, user, pass)
		} else {
			select {
			case ans := <-n.answer:
				user, pass = ans.Ufrag, ans.Pass
				retryRelay = !relay && allow && ans.Relay
			case <-ctx.Done():
				return
			}
			conn, err = a.Dial(ctx, user, pass)
		}
		if err != nil {
			return
		}
		remote := conn.RemoteAddr()
		if remote == nil {
			return
		}
		packet := &packets{conn, remote}
		qt := &quic.Transport{Conn: packet}
		// Closing ICE unblocks the packet reader before Transport.Close joins it.
		shutdown := func() { a.Close(); qt.Close() }
		tlsConf := protocol.Secure(e.cert, server, func(id string) bool { return id == peer })
		qc := &quic.Config{MaxIdleTimeout: 100 * time.Second, KeepAlivePeriod: 40 * time.Second, MaxIncomingStreams: 4, MaxIncomingUniStreams: -1, DisablePathMTUDiscovery: true}
		var q *quic.Conn
		if server {
			lis, x := qt.Listen(tlsConf, qc)
			if x != nil {
				shutdown()
				return
			}
			q, err = lis.Accept(ctx)
		} else {
			q, err = qt.Dial(ctx, remote, tlsConf, qc)
		}
		if err != nil {
			shutdown()
			return
		}
		s := q.ConnectionState().TLS
		key, err := s.ExportKeyingMaterial("struna-session", nil, 16)
		if err != nil {
			q.CloseWithError(1, "identity")
			shutdown()
			return
		}
		route := "direct"
		pref := "1"
		if relay {
			route = "relay"
			pref = "2"
		}
		owned = false
		e.install(networkID, n, &link{peer: peer, route: route, rank: pref + hex.EncodeToString(key),
			open: func(c context.Context) (stream, error) {
				s, err := q.OpenStreamSync(c)
				return quicStream{s}, err
			},
			accept: func(c context.Context) (stream, error) {
				s, err := q.AcceptStream(c)
				return quicStream{s}, err
			},
			close: func() { q.CloseWithError(0, "closed"); shutdown() }})
	})
}
