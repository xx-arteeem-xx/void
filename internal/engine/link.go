package engine

import (
	"context"
	"crypto/tls"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"net"
	"os"
	"sync"
	"time"

	"github.com/hashicorp/yamux"
	"github.com/xx-arteeem-xx/void/internal/protocol"
)

type stream interface {
	io.ReadWriteCloser
	SetDeadline(time.Time) error
}
type link struct {
	peer, route, rank string
	open              func(context.Context) (stream, error)
	accept            func(context.Context) (stream, error)
	close             func()
	ctx               context.Context
	cancel            context.CancelFunc
	once              sync.Once
	work              chan struct{}
}

func (l *link) stop() { l.once.Do(func() { l.cancel(); l.close() }) }

type attempt struct {
	ready, hint chan struct{}
	networkID   uint64
}

func (e *Engine) kick(peer string, fresh bool) {
	e.mu.Lock()
	if !e.known[peer] {
		e.mu.Unlock()
		return
	}
	if fresh {
		delete(e.failures, peer)
	}
	if l := e.links[peer]; l != nil {
		poke(l.work)
		e.mu.Unlock()
		return
	}
	if a := e.attempts[peer]; a != nil {
		if fresh {
			poke(a.hint)
		}
		e.mu.Unlock()
		return
	}
	if e.waiting[peer] && !fresh {
		e.mu.Unlock()
		return
	}
	delete(e.waiting, peer)
	a := &attempt{networkID: e.networkID, ready: make(chan struct{}), hint: make(chan struct{}, 1)}
	e.attempts[peer] = a
	e.mu.Unlock()
	e.start(func() { e.tryPeer(peer, a) })
}
func (e *Engine) tryPeer(peer string, a *attempt) {
	defer func() {
		e.mu.Lock()
		if e.attempts[peer] == a {
			delete(e.attempts, peer)
			if e.links[peer] == nil {
				_, e.waiting[peer] = e.next(peer)
			}
		}
		e.mu.Unlock()
		e.emit(Event{T: "change", Peer: peer})
	}()
	for n := 0; n < 2 && e.ctx.Err() == nil; n++ {
		e.mu.Lock()
		addr := e.lan[peer]
		wan := e.online[peer] && e.ws != nil && !e.cfg.Local
		connected := e.links[peer] != nil || e.attempts[peer] != a
		e.mu.Unlock()
		if connected {
			return
		}
		if addr != "" {
			if e.dialLAN(peer, addr, a.networkID) == nil {
				return
			}
		}
		wait := 900 * time.Millisecond
		if wan {
			e.mu.Lock()
			current := e.attempts[peer] == a
			e.mu.Unlock()
			if !current {
				return
			}
			if e.id < peer {
				e.beginICE(peer, protocol.Signal{}, false)
			} else {
				e.send(protocol.Signal{T: "wake", To: peer})
			}
			wait = 17 * time.Second
		}
		select {
		case <-a.ready:
			return
		case <-e.ctx.Done():
			return
		case <-a.hint:
			n = -1
		case <-time.After(wait):
		}
	}
}
func (e *Engine) acceptLAN() {
	limit := make(chan struct{}, 20)
	for {
		c, err := e.listener.Accept()
		if err != nil {
			return
		}
		select {
		case limit <- struct{}{}:
			e.mu.Lock()
			networkID := e.networkID
			e.mu.Unlock()
			e.start(func() { defer func() { <-limit }(); e.tcpLink(c, "", true, networkID) })
		default:
			c.Close()
		}
	}
}
func (e *Engine) dialLAN(peer, addr string, networkID uint64) error {
	ctx, cancel := context.WithTimeout(e.ctx, 1800*time.Millisecond)
	defer cancel()
	c, err := (&net.Dialer{}).DialContext(ctx, "tcp", addr)
	if err != nil {
		return err
	}
	return e.tcpLink(c, peer, false, networkID)
}
func (e *Engine) tcpLink(raw net.Conn, peer string, server bool, networkID uint64) error {
	check := func(id string) bool {
		if server {
			return e.isKnown(id)
		}
		return id == peer
	}
	conf := protocol.Secure(e.cert, server, check)
	var c *tls.Conn
	if server {
		c = tls.Server(raw, conf)
	} else {
		c = tls.Client(raw, conf)
	}
	c.SetDeadline(time.Now().Add(4 * time.Second))
	if err := c.HandshakeContext(e.ctx); err != nil {
		raw.Close()
		return err
	}
	c.SetDeadline(time.Time{})
	s := c.ConnectionState()
	peer = protocol.PeerID(s)
	rank, err := s.ExportKeyingMaterial("struna-session", nil, 16)
	if err != nil {
		c.Close()
		return err
	}
	cfg := yamux.DefaultConfig()
	cfg.EnableKeepAlive = true
	cfg.KeepAliveInterval = 60 * time.Second
	cfg.ConnectionWriteTimeout = 12 * time.Second
	cfg.LogOutput = io.Discard
	var y *yamux.Session
	if server {
		y, err = yamux.Server(c, cfg)
	} else {
		y, err = yamux.Client(c, cfg)
	}
	if err != nil {
		c.Close()
		return err
	}
	e.install(networkID, nil, &link{peer: peer, route: "lan", rank: "0" + hex.EncodeToString(rank), open: func(context.Context) (stream, error) { return y.OpenStream() }, accept: func(context.Context) (stream, error) { return y.AcceptStream() }, close: func() { raw.Close(); y.Close() }})
	return nil
}
func (e *Engine) install(networkID uint64, negotiation *negotiation, l *link) {
	l.ctx, l.cancel = context.WithCancel(e.ctx)
	l.work = make(chan struct{}, 1)
	e.mu.Lock()
	old := e.links[l.peer]
	if e.networkID != networkID || (negotiation != nil && e.ice[l.peer] != negotiation) || e.ctx.Err() != nil || (old != nil && old.ctx.Err() == nil && old.rank <= l.rank) || (l.route != "lan" && (e.cfg.Local || l.route == "relay" && !e.cfg.Relay)) {
		e.mu.Unlock()
		l.stop()
		return
	}
	e.links[l.peer] = l
	delete(e.reconnect, l.peer)
	delete(e.waiting, l.peer)
	if a := e.attempts[l.peer]; a != nil {
		close(a.ready)
		delete(e.attempts, l.peer)
	}
	if e.locks[l.peer] == nil {
		e.locks[l.peer] = &sync.Mutex{}
	}
	lock := e.locks[l.peer]
	e.mu.Unlock()
	if old != nil {
		old.stop()
	}
	e.emit(Event{T: "change", Peer: l.peer})
	e.start(func() {
		defer func() {
			l.stop()
			e.mu.Lock()
			current := e.links[l.peer] == l
			if current {
				delete(e.links, l.peer)
			}
			e.mu.Unlock()
			e.emit(Event{T: "change", Peer: l.peer})
			if current && e.ctx.Err() == nil {
				if _, ok := e.next(l.peer); ok {
					e.kick(l.peer, false)
				}
			}
		}()
		for {
			st, err := l.accept(l.ctx)
			if err != nil {
				return
			}
			lock.Lock()
			err = e.receive(l.peer, st)
			lock.Unlock()
			st.Close()
			if err != nil {
				return
			}
		}
	})
	e.start(func() {
		defer l.stop()
		for l.ctx.Err() == nil {
			r, ok := e.next(l.peer)
			if !ok {
				select {
				case <-l.ctx.Done():
					return
				case <-l.work:
				}
				continue
			}
			e.mu.Lock()
			if e.links[l.peer] != l {
				e.mu.Unlock()
				return
			}
			e.failures[l.peer]++
			e.mu.Unlock()
			st, err := l.open(l.ctx)
			if err == nil {
				err = e.transmit(l.peer, r, st)
				st.Close()
			}
			if err == nil {
				err = e.delivered(l.peer, r)
			}
			e.mu.Lock()
			if err == nil {
				delete(e.failures, l.peer)
				delete(e.waiting, l.peer)
			} else if e.links[l.peer] == l && e.failures[l.peer] >= 2 {
				e.waiting[l.peer] = true
			}
			e.mu.Unlock()
			if err != nil {
				return
			}
			e.emit(Event{T: "change", Peer: l.peer})
		}
	})
}
func writeJSON(w io.Writer, v any) error {
	b, err := json.Marshal(v)
	if err != nil {
		return err
	}
	var n [4]byte
	binary.BigEndian.PutUint32(n[:], uint32(len(b)))
	if _, err = w.Write(n[:]); err != nil {
		return err
	}
	_, err = w.Write(b)
	return err
}
func readJSON(r io.Reader, v any) error {
	var n [4]byte
	if _, err := io.ReadFull(r, n[:]); err != nil {
		return err
	}
	size := binary.BigEndian.Uint32(n[:])
	if size == 0 || size > 128<<10 {
		return errors.New("повреждён заголовок")
	}
	b := make([]byte, size)
	if _, err := io.ReadFull(r, b); err != nil {
		return err
	}
	return json.Unmarshal(b, v)
}

type receipt struct {
	Done   bool  `json:"done,omitempty"`
	Offset int64 `json:"offset,omitempty"`
}

func transfer(st stream, dst io.Writer, src io.Reader, n int64) error {
	buf := make([]byte, 64<<10)
	for n > 0 {
		st.SetDeadline(time.Now().Add(45 * time.Second))
		k := min(n, int64(len(buf)))
		count, readErr := src.Read(buf[:k])
		if count > 0 {
			written, err := dst.Write(buf[:count])
			if err != nil {
				return err
			}
			if written != count {
				return io.ErrShortWrite
			}
			n -= int64(count)
		}
		if readErr != nil && n > 0 {
			return readErr
		}
	}
	return nil
}
func (e *Engine) transmit(p string, r Record, st stream) error {
	st.SetDeadline(time.Now().Add(45 * time.Second))
	if err := writeJSON(st, r.Message); err != nil {
		return err
	}
	var ack receipt
	if err := readJSON(st, &ack); err != nil {
		return err
	}
	if ack.Done {
		return nil
	}
	if !r.attachment() || ack.Offset < 0 || ack.Offset > r.Size {
		return errors.New("неверное подтверждение файла")
	}
	f, err := os.Open(e.blob(p, r.ID))
	if err != nil {
		return err
	}
	defer f.Close()
	if _, err = f.Seek(ack.Offset, io.SeekStart); err != nil {
		return err
	}
	if err = transfer(st, st, f, r.Size-ack.Offset); err != nil {
		return err
	}
	st.SetDeadline(time.Now().Add(3 * time.Minute))
	if err = readJSON(st, &ack); err != nil {
		return err
	}
	if !ack.Done {
		return errors.New("нет подтверждения")
	}
	return nil
}
func (e *Engine) receive(p string, st stream) error {
	st.SetDeadline(time.Now().Add(45 * time.Second))
	var m Message
	if err := readJSON(st, &m); err != nil {
		return err
	}
	if err := m.validate(); err != nil {
		return err
	}
	if e.hasRecord(p, m.ID) {
		return writeJSON(st, receipt{Done: true})
	}
	if m.attachment() {
		dest := e.blob(p, m.ID)
		tmp := dest + ".part"
		// A crash between rename and the database commit can leave a complete file.
		if stt, err := os.Stat(dest); err == nil && stt.Size() == m.Size {
			if err = os.Rename(dest, tmp); err != nil {
				return err
			}
		}
		f, err := os.OpenFile(tmp, os.O_CREATE|os.O_RDWR, 0600)
		if err != nil {
			return err
		}
		defer f.Close()
		off, err := f.Seek(0, io.SeekEnd)
		if err != nil {
			return err
		}
		if off > m.Size {
			if err = f.Truncate(0); err != nil {
				return err
			}
			off, err = f.Seek(0, 0)
			if err != nil {
				return err
			}
		}
		if err = writeJSON(st, receipt{Offset: off}); err != nil {
			return err
		}
		if err = transfer(st, f, st, m.Size-off); err != nil {
			return err
		}
		if err = f.Sync(); err != nil {
			return err
		}
		if err = f.Close(); err != nil {
			return err
		}
		hash, _, err := digest(tmp)
		if err != nil {
			return err
		}
		if hash != m.Digest {
			os.Remove(tmp)
			return errors.New("не совпала контрольная сумма")
		}
		if err = os.Rename(tmp, dest); err != nil {
			return err
		}
	}
	added, err := e.insert(p, m, false)
	if err != nil {
		return err
	}
	if added {
		e.emit(Event{T: "incoming", Peer: p, Info: m.preview()})
	}
	st.SetDeadline(time.Now().Add(30 * time.Second))
	return writeJSON(st, receipt{Done: true})
}
