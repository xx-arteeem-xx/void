package engine

import (
	"crypto/ed25519"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"time"

	"github.com/xx-arteeem-xx/void/internal/protocol"
	bolt "go.etcd.io/bbolt"
)

const MaxAttachment int64 = 512 << 20

var validID = regexp.MustCompile(`^[a-f0-9]{32}$`)
var validHash = regexp.MustCompile(`^[a-f0-9]{64}$`)

type Config struct {
	Name            string `json:"name"`
	Invite          string `json:"invite"`
	Registered      bool   `json:"registered"`
	Local           bool   `json:"local"`
	Relay           bool   `json:"relay"`
	RelayConfigured bool   `json:"relayConfigured"`
}
type Contact struct {
	protocol.Peer
	Last    string `json:"last"`
	At      int64  `json:"at"`
	Unread  int    `json:"unread"`
	Route   string `json:"route,omitempty"`
	Waiting bool   `json:"waiting,omitempty"`
}
type Message struct {
	ID      string   `json:"id"`
	Kind    string   `json:"kind"`
	Text    string   `json:"text,omitempty"`
	At      int64    `json:"at"`
	File    string   `json:"file,omitempty"`
	Mime    string   `json:"mime,omitempty"`
	Size    int64    `json:"size,omitempty"`
	Digest  string   `json:"digest,omitempty"`
	Lat     float64  `json:"lat,omitempty"`
	Lon     float64  `json:"lon,omitempty"`
	Options []string `json:"options,omitempty"`
	Target  string   `json:"target,omitempty"`
	Choice  int      `json:"choice,omitempty"`
	Reply   string   `json:"reply,omitempty"`
}
type Record struct {
	Message
	Out    bool   `json:"out"`
	Sent   bool   `json:"sent"`
	Seq    uint64 `json:"seq"`
	Mine   int    `json:"mine,omitempty"`
	Theirs int    `json:"theirs,omitempty"`
	Path   string `json:"path,omitempty"`
}

func (m Message) attachment() bool {
	return m.Kind == "file" || m.Kind == "photo" || m.Kind == "video" || m.Kind == "voice"
}
func (m Message) validate() error {
	bad := errors.New("Недопустимое содержимое сообщения")
	if !validID.MatchString(m.ID) || len(m.Text) > 16000 || len(m.Reply) > 512 || m.At <= 0 {
		return bad
	}
	switch m.Kind {
	case "text":
		if strings.TrimSpace(m.Text) == "" {
			return bad
		}
	case "sticker":
		if len(m.Text) != 1 || m.Text[0] < '0' || m.Text[0] > '7' {
			return bad
		}
	case "file", "photo", "video", "voice":
		if m.Size < 0 || m.Size > MaxAttachment || len(m.File) > 512 || m.File == "" || strings.ContainsAny(m.File, "/\\\x00\r\n") || len(m.Mime) > 128 || strings.ContainsAny(m.Mime, "\r\n\x00") || !validHash.MatchString(m.Digest) {
			return bad
		}
	case "location":
		if m.Lat < -90 || m.Lat > 90 || m.Lon < -180 || m.Lon > 180 {
			return bad
		}
	case "poll":
		if strings.TrimSpace(m.Text) == "" || len(m.Options) < 2 || len(m.Options) > 8 {
			return bad
		}
		seen := map[string]bool{}
		for _, s := range m.Options {
			v := strings.TrimSpace(s)
			if v == "" || len(v) > 240 || seen[v] {
				return bad
			}
			seen[v] = true
		}
	case "vote":
		if !validID.MatchString(m.Target) || m.Choice < 1 || m.Choice > 8 {
			return bad
		}
	default:
		return bad
	}
	return nil
}
func (m Message) preview() string {
	switch m.Kind {
	case "text":
		return string([]rune(m.Text)[:min(120, len([]rune(m.Text)))])
	case "file":
		return "Файл · " + m.File
	case "photo":
		return "Фотография"
	case "video":
		return "Видео"
	case "voice":
		return "Голосовое сообщение"
	case "location":
		return "Геопозиция"
	case "sticker":
		return "Стикер"
	case "poll":
		return "Опрос · " + m.Text
	default:
		return "Ответ на опрос"
	}
}
func encode(v any) []byte    { b, _ := json.Marshal(v); return b }
func seqKey(s uint64) []byte { b := make([]byte, 8); binary.BigEndian.PutUint64(b, s); return b }
func nested(tx *bolt.Tx, b, peer string) *bolt.Bucket {
	return tx.Bucket([]byte(b)).Bucket([]byte(peer))
}
func storeOpen(db *bolt.DB) (ed25519.PrivateKey, Config, error) {
	var key ed25519.PrivateKey
	var cfg Config
	err := db.Update(func(tx *bolt.Tx) error {
		for _, n := range []string{"settings", "contacts", "records", "timeline", "outbox"} {
			if _, e := tx.CreateBucketIfNotExists([]byte(n)); e != nil {
				return e
			}
		}
		b := tx.Bucket([]byte("settings"))
		v := b.Get([]byte("key"))
		if v == nil {
			_, k, e := ed25519.GenerateKey(rand.Reader)
			if e != nil {
				return e
			}
			if e = b.Put([]byte("key"), k); e != nil {
				return e
			}
			v = k
		}
		if len(v) != ed25519.PrivateKeySize {
			return errors.New("повреждён ключ профиля")
		}
		key = append(ed25519.PrivateKey{}, v...)
		if v = b.Get([]byte("config")); v != nil {
			if err := json.Unmarshal(v, &cfg); err != nil {
				return err
			}
		}
		// Old profiles used opt-in TURN. Migrate once, then always honour the switch.
		if !cfg.RelayConfigured {
			cfg.Relay, cfg.RelayConfigured = true, true
			return b.Put([]byte("config"), encode(cfg))
		}
		return nil
	})
	return key, cfg, err
}
func (e *Engine) saveCfg(c Config) error {
	return e.db.Update(func(tx *bolt.Tx) error { return tx.Bucket([]byte("settings")).Put([]byte("config"), encode(c)) })
}
func (e *Engine) addPeer(p protocol.Peer) error {
	return e.mergePeers([]protocol.Peer{p})
}
func (e *Engine) mergePeers(peers []protocol.Peer) error {
	if len(peers) == 0 {
		return nil
	}
	for _, p := range peers {
		if _, err := protocol.Key(p.ID); err != nil || p.ID == e.id {
			return errors.New("Некорректный контакт")
		}
		if _, err := protocol.Name(p.Name); err != nil {
			return err
		}
	}
	err := e.db.Update(func(tx *bolt.Tx) error {
		b := tx.Bucket([]byte("contacts"))
		for _, p := range peers {
			var c Contact
			if v := b.Get([]byte(p.ID)); v != nil {
				if err := json.Unmarshal(v, &c); err != nil {
					return err
				}
				if c.Name == p.Name {
					continue
				}
			}
			c.ID, c.Name = p.ID, p.Name
			for _, n := range []string{"records", "timeline", "outbox"} {
				if _, e := tx.Bucket([]byte(n)).CreateBucketIfNotExists([]byte(p.ID)); e != nil {
					return e
				}
			}
			if err := b.Put([]byte(p.ID), encode(c)); err != nil {
				return err
			}
		}
		return nil
	})
	if err == nil {
		e.mu.Lock()
		for _, p := range peers {
			e.known[p.ID] = true
			e.online[p.ID] = p.Online
		}
		e.mu.Unlock()
	}
	return err
}
func (e *Engine) contacts() []Contact {
	cs := []Contact{}
	e.db.View(func(tx *bolt.Tx) error {
		return tx.Bucket([]byte("contacts")).ForEach(func(_, v []byte) error {
			var c Contact
			if json.Unmarshal(v, &c) == nil {
				cs = append(cs, c)
			}
			return nil
		})
	})
	e.mu.Lock()
	for i := range cs {
		p := cs[i].ID
		cs[i].Online = e.online[p] || e.links[p] != nil
		if l := e.links[p]; l != nil {
			cs[i].Route = l.route
		}
		cs[i].Waiting = e.waiting[p]
	}
	e.mu.Unlock()
	sort.Slice(cs, func(i, j int) bool {
		if cs[i].At == cs[j].At {
			return cs[i].Name < cs[j].Name
		}
		return cs[i].At > cs[j].At
	})
	return cs
}
func (e *Engine) blob(peer, id string) string { return filepath.Join(e.root, "blobs", peer+"."+id) }
func (e *Engine) messages(peer string, before uint64) []Record {
	rs := []Record{}
	e.db.View(func(tx *bolt.Tx) error {
		b := nested(tx, "timeline", peer)
		if b == nil {
			return nil
		}
		cur := b.Cursor()
		var k, v []byte
		if before == 0 {
			k, v = cur.Last()
		} else {
			k, v = cur.Seek(seqKey(before))
			if k == nil {
				k, v = cur.Last()
			} else {
				k, v = cur.Prev()
			}
		}
		for ; k != nil && len(rs) < 60; k, v = cur.Prev() {
			var r Record
			if json.Unmarshal(nested(tx, "records", peer).Get(v), &r) == nil {
				if r.attachment() {
					r.Path = e.blob(peer, r.ID)
				}
				rs = append(rs, r)
			}
		}
		return nil
	})
	return rs
}
func (e *Engine) markRead(peer string) error {
	return e.db.Update(func(tx *bolt.Tx) error {
		b := tx.Bucket([]byte("contacts"))
		var c Contact
		if json.Unmarshal(b.Get([]byte(peer)), &c) != nil {
			return errors.New("Контакт не найден")
		}
		if c.Unread == 0 {
			return nil
		}
		c.Unread = 0
		return b.Put([]byte(peer), encode(c))
	})
}
func (e *Engine) hasRecord(peer, id string) bool {
	exists := false
	e.db.View(func(tx *bolt.Tx) error {
		b := nested(tx, "records", peer)
		exists = b != nil && b.Get([]byte(id)) != nil
		return nil
	})
	return exists
}
func (e *Engine) insert(peer string, m Message, out bool) (bool, error) {
	inserted := false
	err := e.db.Update(func(tx *bolt.Tx) error {
		records := nested(tx, "records", peer)
		if records == nil {
			return errors.New("Контакт не найден")
		}
		if records.Get([]byte(m.ID)) != nil {
			return nil
		}
		timeLine := nested(tx, "timeline", peer)
		seq, err := timeLine.NextSequence()
		if err != nil {
			return err
		}
		r := Record{Message: m, Out: out, Sent: !out, Seq: seq}
		if m.Kind == "vote" {
			var poll Record
			if json.Unmarshal(records.Get([]byte(m.Target)), &poll) != nil || poll.Kind != "poll" || m.Choice > len(poll.Options) {
				return errors.New("Опрос недоступен")
			}
			if out {
				poll.Mine = m.Choice
			} else {
				poll.Theirs = m.Choice
			}
			if err = records.Put([]byte(m.Target), encode(poll)); err != nil {
				return err
			}
		} else if err = timeLine.Put(seqKey(seq), []byte(m.ID)); err != nil {
			return err
		}
		if err = records.Put([]byte(m.ID), encode(r)); err != nil {
			return err
		}
		if out {
			if err = nested(tx, "outbox", peer).Put(seqKey(seq), []byte(m.ID)); err != nil {
				return err
			}
		}
		b := tx.Bucket([]byte("contacts"))
		var c Contact
		if err = json.Unmarshal(b.Get([]byte(peer)), &c); err != nil {
			return err
		}
		c.Last = m.preview()
		c.At = time.Now().UnixMilli()
		if !out {
			c.Unread++
		}
		inserted = true
		return b.Put([]byte(peer), encode(c))
	})
	return inserted, err
}
func (e *Engine) next(peer string) (Record, bool) {
	var r Record
	found := false
	e.db.View(func(tx *bolt.Tx) error {
		b := nested(tx, "outbox", peer)
		if b == nil {
			return nil
		}
		_, id := b.Cursor().First()
		if id != nil {
			found = json.Unmarshal(nested(tx, "records", peer).Get(id), &r) == nil
		}
		return nil
	})
	return r, found
}
func (e *Engine) delivered(peer string, r Record) error {
	return e.db.Update(func(tx *bolt.Tx) error {
		b := nested(tx, "records", peer)
		var latest Record
		if err := json.Unmarshal(b.Get([]byte(r.ID)), &latest); err != nil {
			return err
		}
		latest.Sent = true
		if err := b.Put([]byte(r.ID), encode(latest)); err != nil {
			return err
		}
		return nested(tx, "outbox", peer).Delete(seqKey(r.Seq))
	})
}
func digest(path string) (string, int64, error) {
	f, err := os.Open(path)
	if err != nil {
		return "", 0, err
	}
	defer f.Close()
	h := sha256.New()
	n, err := io.Copy(h, f)
	return hex.EncodeToString(h.Sum(nil)), n, err
}
func (e *Engine) enqueue(peer string, m Message, stage string) (string, error) {
	if !e.isKnown(peer) {
		return "", errors.New("Контакт не найден")
	}
	m.ID = protocol.Token(16)
	m.At = time.Now().UnixMilli()
	if m.attachment() {
		if !validID.MatchString(stage) {
			return "", errors.New("Файл не подготовлен")
		}
		src := filepath.Join(e.root, "import", stage)
		st, err := os.Stat(src)
		if err != nil {
			return "", err
		}
		if st.Size() > MaxAttachment {
			return "", fmt.Errorf("Максимальный размер файла — %d МиБ", MaxAttachment>>20)
		}
		m.Digest, m.Size, err = digest(src)
		if err != nil {
			return "", err
		}
		if err = m.validate(); err != nil {
			return "", err
		}
		if err = os.Rename(src, e.blob(peer, m.ID)); err != nil {
			return "", err
		}
	}
	if err := m.validate(); err != nil {
		return "", err
	}
	if _, err := e.insert(peer, m, true); err != nil {
		if m.attachment() {
			os.Remove(e.blob(peer, m.ID))
		}
		return "", err
	}
	e.emit(Event{T: "change", Peer: peer})
	e.kick(peer, false)
	return m.ID, nil
}
