package engine

import (
	"context"
	"crypto/ed25519"
	"crypto/tls"
	"encoding/json"
	"errors"
	"net"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/gorilla/websocket"
	"github.com/xx-arteeem-xx/void/internal/protocol"
	bolt "go.etcd.io/bbolt"
)

type Event struct {
	T     string          `json:"t"`
	Peer  string          `json:"peer,omitempty"`
	Ref   string          `json:"ref,omitempty"`
	Info  string          `json:"info,omitempty"`
	Peers []protocol.Peer `json:"peers,omitempty"`
}
type Engine struct {
	root, id               string
	db                     *bolt.DB
	key                    ed25519.PrivateKey
	cert                   tls.Certificate
	listener               net.Listener
	ctx                    context.Context
	cancel                 context.CancelFunc
	life                   sync.Mutex
	closed                 bool
	wg                     sync.WaitGroup
	mu                     sync.Mutex
	cfg                    Config
	rev                    uint64
	status                 string
	ws                     *websocket.Conn
	writeMu                sync.Mutex
	known, online, waiting map[string]bool
	failures               map[string]int
	lan                    map[string]string
	links                  map[string]*link
	attempts               map[string]*attempt
	ice                    map[string]*negotiation
	locks                  map[string]*sync.Mutex
	turnUser, turnPass     string
	networkID              uint64
	reconnect              map[string]bool
	cancelSession          context.CancelFunc
	events                 chan Event
	reload                 chan struct{}
}

func Open(root string) (*Engine, error) {
	for _, s := range []string{"", "blobs", "import"} {
		if err := os.MkdirAll(filepath.Join(root, s), 0700); err != nil {
			return nil, err
		}
	}
	db, err := bolt.Open(filepath.Join(root, "struna.db"), 0600, &bolt.Options{Timeout: time.Second})
	if err != nil {
		return nil, err
	}
	key, cfg, err := storeOpen(db)
	if err != nil {
		db.Close()
		return nil, err
	}
	cert, err := protocol.Certificate(key)
	if err != nil {
		db.Close()
		return nil, err
	}
	l, err := net.Listen("tcp", ":0")
	if err != nil {
		db.Close()
		return nil, err
	}
	ctx, cancel := context.WithCancel(context.Background())
	e := &Engine{
		root: root, id: protocol.KeyID(key.Public().(ed25519.PublicKey)), key: key,
		cert: cert, db: db, listener: l, ctx: ctx, cancel: cancel, cfg: cfg,
		status: "Каталог отключён", reconnect: make(map[string]bool),
		known: map[string]bool{}, online: map[string]bool{}, waiting: map[string]bool{},
		lan: map[string]string{}, links: map[string]*link{}, attempts: map[string]*attempt{},
		failures: map[string]int{}, ice: map[string]*negotiation{}, locks: map[string]*sync.Mutex{},
		events: make(chan Event, 128), reload: make(chan struct{}, 1),
	}
	for _, p := range e.contacts() {
		e.known[p.ID] = true
	}
	for p := range e.known {
		if _, ok := e.next(p); ok {
			e.kick(p, false)
		}
	}
	e.start(e.acceptLAN)
	e.start(e.directoryLoop)
	return e, nil
}
func (e *Engine) start(f func()) {
	e.life.Lock()
	defer e.life.Unlock()
	if e.closed {
		return
	}
	e.wg.Add(1)
	go func() { defer e.wg.Done(); f() }()
}
func (e *Engine) Close() {
	e.life.Lock()
	if e.closed {
		e.life.Unlock()
		return
	}
	e.closed = true
	e.cancel()
	e.life.Unlock()
	e.listener.Close()
	e.mu.Lock()
	if e.ws != nil {
		e.ws.Close()
	}
	var ls []*link
	for _, l := range e.links {
		ls = append(ls, l)
	}
	e.mu.Unlock()
	for _, l := range ls {
		l.stop()
	}
	e.wg.Wait()
	e.db.Close()
}
func (e *Engine) isKnown(p string) bool { e.mu.Lock(); defer e.mu.Unlock(); return e.known[p] }
func (e *Engine) emit(v Event) {
	select {
	case e.events <- v:
	case <-e.ctx.Done():
	default:
		if v.T != "change" && v.T != "state" {
			select {
			case e.events <- v:
			case <-e.ctx.Done():
			case <-time.After(100 * time.Millisecond):
			}
		}
	}
}
func (e *Engine) Event() string {
	select {
	case v := <-e.events:
		return string(encode(v))
	case <-e.ctx.Done():
		return "{}"
	case <-time.After(55 * time.Second):
		return "{}"
	}
}
func (e *Engine) state() map[string]any {
	e.mu.Lock()
	c, online, status := e.cfg, e.ws != nil, e.status
	e.mu.Unlock()
	return map[string]any{"profile": c, "id": e.id, "port": e.listener.Addr().(*net.TCPAddr).Port, "online": online, "status": status, "contacts": e.contacts()}
}
func poke(ch chan struct{}) {
	select {
	case ch <- struct{}{}:
	default:
	}
}
func (e *Engine) reconfigure(c Config) error {
	e.mu.Lock()
	if e.cfg.Registered {
		old, _ := protocol.ParseInvite(e.cfg.Invite)
		next, _ := protocol.ParseInvite(c.Invite)
		if c.Name != e.cfg.Name || old.ID != next.ID {
			e.mu.Unlock()
			return errors.New("Используйте имя и ключ своего каталога")
		}
		c.Registered = true
	}
	if err := e.saveCfg(c); err != nil {
		e.mu.Unlock()
		return err
	}
	e.cfg = c
	e.rev++
	if e.cancelSession != nil {
		e.cancelSession()
	}
	e.online = map[string]bool{}
	if e.ws != nil {
		e.ws.Close()
		e.ws = nil
	}
	e.turnUser, e.turnPass = "", ""
	var closeLinks []*link
	for peer, l := range e.links {
		if (c.Local && l.route != "lan") || (!c.Relay && l.route == "relay") {
			closeLinks = append(closeLinks, l)
			delete(e.links, peer)
			e.reconnect[peer] = true
		}
	}
	// A settings change also replaces the signalling session. Do not let an
	// old direct attempt suppress a new one with the updated TURN preference.
	e.cancelAttemptsLocked()
	e.mu.Unlock()
	for _, l := range closeLinks {
		e.start(l.stop)
	}
	poke(e.reload)
	e.emit(Event{T: "state"})
	return nil
}
func (e *Engine) send(s protocol.Signal) error {
	e.mu.Lock()
	w := e.ws
	e.mu.Unlock()
	if w == nil {
		return errors.New("Каталог недоступен")
	}
	e.writeMu.Lock()
	defer e.writeMu.Unlock()
	w.SetWriteDeadline(time.Now().Add(4 * time.Second))
	err := w.WriteJSON(s)
	if err != nil {
		w.Close()
	}
	return err
}
func (e *Engine) directoryLoop() {
	backoff := time.Second
	for e.ctx.Err() == nil {
		e.mu.Lock()
		c, rev := e.cfg, e.rev
		ctx, cancel := context.WithCancel(e.ctx)
		e.cancelSession = cancel
		e.mu.Unlock()
		if c.Invite == "" || c.Local {
			cancel()
			e.setStatus("Локальная сеть")
			select {
			case <-e.ctx.Done():
				return
			case <-e.reload:
			}
			backoff = time.Second
			continue
		}
		e.setStatus("Подключение к каталогу")
		online, denied, err := e.session(ctx, c, rev)
		cancel()
		if e.ctx.Err() != nil {
			return
		}
		e.mu.Lock()
		same := rev == e.rev
		e.mu.Unlock()
		if !same {
			backoff = time.Second
			continue
		}
		if err != nil {
			e.setStatus(err.Error())
		}
		if denied {
			select {
			case <-e.ctx.Done():
				return
			case <-e.reload:
			}
			backoff = time.Second
			continue
		}
		if online {
			backoff = time.Second
		}
		select {
		case <-e.ctx.Done():
			return
		case <-e.reload:
			backoff = time.Second
		case <-time.After(backoff):
			backoff = min(time.Minute, backoff*2)
		}
	}
}
func (e *Engine) setStatus(s string) {
	e.mu.Lock()
	e.status = s
	e.mu.Unlock()
	e.emit(Event{T: "state"})
}
func (e *Engine) session(ctx context.Context, c Config, rev uint64) (bool, bool, error) {
	inv, err := protocol.ParseInvite(c.Invite)
	if err != nil {
		return false, true, err
	}
	secure := protocol.Secure(e.cert, false, func(id string) bool { return id == inv.ID })
	secure.NextProtos = nil
	secure.Certificates = nil
	dial := websocket.Dialer{TLSClientConfig: secure, HandshakeTimeout: 5 * time.Second}
	ws, _, err := dial.DialContext(ctx, "wss://"+inv.Host+"/v1/link", nil)
	if err != nil {
		return false, false, errors.New("Каталог недоступен. Проверяем локальную сеть")
	}
	defer ws.Close()
	stop := context.AfterFunc(ctx, func() { ws.Close() })
	defer stop()
	ws.SetReadLimit(8 << 20)
	ws.SetReadDeadline(time.Now().Add(8 * time.Second))
	var s protocol.Signal
	if err = ws.ReadJSON(&s); err != nil || s.T != "challenge" {
		return false, false, errors.New("Каталог не ответил")
	}
	err = ws.WriteJSON(protocol.Signal{T: "auth", ID: e.id, Name: c.Name, Sig: ed25519.Sign(e.key, protocol.Proof(s.Nonce, c.Name, inv.ID))})
	if err != nil {
		return false, false, err
	}
	s = protocol.Signal{}
	if err = ws.ReadJSON(&s); err != nil {
		return false, false, err
	}
	if s.T != "welcome" {
		return false, true, errors.New(s.Error)
	}
	e.mu.Lock()
	if rev != e.rev {
		e.mu.Unlock()
		return false, false, nil
	}
	c.Registered = true
	if err = e.saveCfg(c); err != nil {
		e.mu.Unlock()
		return false, false, err
	}
	e.cfg = c
	e.ws = ws
	e.turnUser, e.turnPass = s.TurnUser, s.TurnPass
	e.status = "Каталог на связи"
	e.mu.Unlock()
	defer func() {
		e.mu.Lock()
		if e.ws == ws {
			e.ws = nil
			clear(e.online)
			e.turnUser, e.turnPass = "", ""
		}
		e.mu.Unlock()
		e.emit(Event{T: "state"})
	}()
	if err = e.mergePeers(s.Peers); err != nil {
		return true, false, err
	}
	for _, p := range s.Peers {
		if p.Online {
			e.resumePeer(p.ID, false)
		}
	}
	e.emit(Event{T: "state"})
	reset := func() error { return ws.SetReadDeadline(time.Now().Add(80 * time.Second)) }
	reset()
	ws.SetPingHandler(func(data string) error {
		reset()
		return ws.WriteControl(websocket.PongMessage, []byte(data), time.Now().Add(5*time.Second))
	})
	for {
		var v protocol.Signal
		if err = ws.ReadJSON(&v); err != nil {
			return true, false, errors.New("Связь с каталогом прервана")
		}
		if ctx.Err() != nil {
			return true, false, ctx.Err()
		}
		switch v.T {
		case "turn":
			e.mu.Lock()
			e.turnUser, e.turnPass = v.TurnUser, v.TurnPass
			e.mu.Unlock()
		case "found":
			e.emit(Event{T: "found", Ref: v.Ref, Peers: v.Peers})
		case "error":
			e.emit(Event{T: "error", Info: v.Error, Ref: v.Ref})
		case "paired", "presence":
			if v.Peer != nil && e.addPeer(*v.Peer) == nil {
				p := v.Peer
				e.emit(Event{T: v.T, Peer: p.ID, Ref: v.Ref})
				if p.Online {
					// A new remote directory session may arrive before the previous
					// ICE timeout. Its offer or wake must use fresh credentials.
					if v.T == "presence" {
						e.mu.Lock()
						if n := e.ice[p.ID]; n != nil && e.links[p.ID] == nil {
							n.cancel()
							delete(e.ice, p.ID)
							e.reconnect[p.ID] = true
						}
						e.mu.Unlock()
					}
					e.resumePeer(p.ID, v.T == "paired" && v.Ref != "")
				}
			}
		case "wake", "offer", "answer", "candidate":
			if e.isKnown(v.From) {
				e.onSignal(v)
			}
		}
	}
}

func (e *Engine) cancelAttemptsLocked() {
	for peer, a := range e.attempts {
		e.reconnect[peer] = true
		close(a.ready)
	}
	for peer, n := range e.ice {
		e.reconnect[peer] = true
		n.cancel()
	}
	clear(e.attempts)
	clear(e.ice)
}

// networkChanged invalidates every transport tied to the previous Android
// network. Never wait for QUIC timeouts on the UI thread or clear the outbox.
func (e *Engine) networkChanged(visible string) {
	e.mu.Lock()
	e.networkID++
	e.rev++
	if e.cancelSession != nil {
		e.cancelSession()
	}
	ws, links := e.ws, e.links
	e.ws, e.links = nil, make(map[string]*link)
	if e.known[visible] {
		e.reconnect[visible] = true
	}
	for peer := range links {
		e.reconnect[peer] = true
	}
	e.cancelAttemptsLocked()
	clear(e.online)
	clear(e.lan)
	clear(e.failures)
	e.turnUser, e.turnPass = "", ""
	e.mu.Unlock()
	if ws != nil {
		ws.Close()
	}
	for _, l := range links {
		e.start(l.stop)
	}
	poke(e.reload)
	e.emit(Event{T: "state"})
}

// A fresh directory snapshot or presence notification is the first reliable
// point to restart ICE. Local-only peers are picked up by LAN discovery.
func (e *Engine) resumePeer(peer string, open bool) {
	e.mu.Lock()
	resume := e.reconnect[peer]
	delete(e.reconnect, peer)
	e.mu.Unlock()
	if _, pending := e.next(peer); pending || resume || open {
		e.kick(peer, true)
	}
}
func (e *Engine) LAN(peer, addr string) {
	if !e.isKnown(peer) {
		return
	}
	e.mu.Lock()
	old := e.lan[peer]
	if addr == "" {
		delete(e.lan, peer)
	} else {
		e.lan[peer] = addr
	}
	e.mu.Unlock()
	if addr != "" && old != addr {
		e.kick(peer, true)
	}
	e.emit(Event{T: "change", Peer: peer})
}

type request struct {
	Op, Peer, Name, Invite, Query, Ref, Address, Stage string
	Local, Relay                                       bool
	Before                                             uint64
	Message                                            Message
}

func (e *Engine) Call(s string) string {
	var r request
	if err := json.Unmarshal([]byte(s), &r); err != nil {
		return string(encode(map[string]string{"error": err.Error()}))
	}
	var result any = map[string]bool{"ok": true}
	var err error
	switch r.Op {
	case "state":
		result = e.state()
	case "configure":
		var name string
		name, err = protocol.Name(r.Name)
		if err == nil {
			_, err = protocol.ParseInvite(r.Invite)
		}
		if err == nil {
			e.mu.Lock()
			c := e.cfg
			e.mu.Unlock()
			c.Name = name
			c.Invite = strings.TrimSpace(r.Invite)
			err = e.reconfigure(c)
		}
	case "mode":
		e.mu.Lock()
		c := e.cfg
		e.mu.Unlock()
		c.Local = r.Local
		c.Relay, c.RelayConfigured = r.Relay, true
		err = e.reconfigure(c)
	case "network":
		e.networkChanged(r.Peer)
	case "find":
		err = e.send(protocol.Signal{T: "find", Query: r.Query, Ref: r.Ref})
	case "pair":
		err = e.send(protocol.Signal{T: "pair", To: r.Peer, Ref: r.Ref})
	case "lan":
		e.LAN(r.Peer, r.Address)
	case "open":
		if e.isKnown(r.Peer) {
			e.kick(r.Peer, true)
			err = e.markRead(r.Peer)
		}
	case "read":
		err = e.markRead(r.Peer)
	case "messages":
		result = map[string]any{"items": e.messages(r.Peer, r.Before)}
	case "send":
		var id string
		id, err = e.enqueue(r.Peer, r.Message, r.Stage)
		result = map[string]string{"id": id}
	default:
		err = errors.New("Неизвестная команда")
	}
	if err != nil {
		return string(encode(map[string]string{"error": err.Error()}))
	}
	return string(encode(result))
}
