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
	agent   *ice.Agent
	cancel  context.CancelFunc
	answer  chan protocol.Signal
}

func (e *Engine) onSignal(s protocol.Signal) {
	switch s.T {
	case "wake":
		if e.id < s.From {
			e.beginICE(s.From, "", "", "")
		}
	case "offer":
		if e.id > s.From && validID.MatchString(s.Session) && s.Ufrag != "" && s.Pass != "" {
			e.beginICE(s.From, s.Session, s.Ufrag, s.Pass)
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
		if c, err := ice.UnmarshalCandidate(s.Candidate); err == nil {
			n.agent.AddRemoteCandidate(c)
		}
	}
}
func (e *Engine) beginICE(peer, session, user, pass string) {
	e.mu.Lock()
	if e.cfg.Local || e.ws == nil || e.links[peer] != nil || e.ice[peer] != nil {
		e.mu.Unlock()
		return
	}
	inv, _ := protocol.ParseInvite(e.cfg.Invite)
	allow := e.cfg.Relay
	u, p := e.turnUser, e.turnPass
	relayOnly := e.relayOnly
	server := session != ""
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
	if allow && u != "" {
		if t, x := stun.ParseURI("turn:" + inv.Host + "?transport=udp"); x == nil {
			t.Username = u
			t.Password = p
			cfg.Urls = append(cfg.Urls, t)
			cfg.CandidateTypes = append(cfg.CandidateTypes, ice.CandidateTypeRelay)
			if relayOnly {
				cfg.CandidateTypes = []ice.CandidateType{ice.CandidateTypeRelay}
				cfg.Urls = []*stun.URI{t}
			}
		}
	}
	a, err := ice.NewAgent(cfg)
	if err != nil {
		e.mu.Unlock()
		return
	}
	ctx, cancel := context.WithTimeout(e.ctx, 11*time.Second)
	n := &negotiation{session: session, agent: a, cancel: cancel, answer: make(chan protocol.Signal, 1)}
	e.ice[peer] = n
	e.mu.Unlock()
	e.start(func() {
		owned := true
		defer func() {
			cancel()
			if owned {
				a.Close()
			}
			e.mu.Lock()
			if e.ice[peer] == n {
				delete(e.ice, peer)
			}
			e.mu.Unlock()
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
		if err = e.send(protocol.Signal{T: kind, To: peer, Session: session, Ufrag: lu, Pass: lp}); err != nil {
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
		if cp, x := a.GetSelectedCandidatePair(); x == nil && cp != nil && (cp.Local.Type() == ice.CandidateTypeRelay || cp.Remote.Type() == ice.CandidateTypeRelay) {
			route = "relay"
			pref = "2"
		}
		owned = false
		e.install(&link{peer: peer, route: route, rank: pref + hex.EncodeToString(key),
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
