package engine

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"net"
	"os"
	"testing"
	"time"

	"github.com/xx-arteeem-xx/void/internal/protocol"
)

func newClient(t *testing.T, dir string) *Engine {
	t.Helper()
	e, x := Open(dir)
	if x != nil {
		t.Fatal(x)
	}
	t.Cleanup(e.Close)
	return e
}

func TestResumeAndDuplicate(t *testing.T) {
	a := newClient(t, t.TempDir())
	b := newClient(t, t.TempDir())
	b.addPeer(protocol.Peer{ID: a.id, Name: "Алиса"})
	data := bytes.Repeat([]byte{49, 17, 188}, 40000)
	hash := sha256.Sum256(data)
	m := Message{ID: protocol.Token(16), At: time.Now().UnixMilli(), Kind: "file", File: "данные.bin", Size: int64(len(data)), Digest: hex.EncodeToString(hash[:])}
	exchange := func(send func(net.Conn)) {
		c, s := net.Pipe()
		done := make(chan error, 1)
		go func() { defer s.Close(); done <- b.receive(a.id, s) }()
		send(c)
		c.Close()
		<-done
	}
	exchange(func(c net.Conn) {
		writeJSON(c, m)
		var x receipt
		if readJSON(c, &x) != nil {
			t.Fatal("header")
		}
		c.Write(data[:12345])
	})
	exchange(func(c net.Conn) {
		writeJSON(c, m)
		var x receipt
		readJSON(c, &x)
		if x.Offset != 12345 {
			t.Fatalf("offset %d", x.Offset)
		}
		c.Write(data[x.Offset:])
		readJSON(c, &x)
		if !x.Done {
			t.Fatal("missing ACK")
		}
	})
	exchange(func(c net.Conn) {
		writeJSON(c, m)
		var x receipt
		readJSON(c, &x)
		if !x.Done {
			t.Fatal("not deduplicated")
		}
	})
	if len(b.messages(a.id, 0)) != 1 || b.contacts()[0].Unread != 1 {
		t.Fatal("duplicate shown")
	}
	got, err := os.ReadFile(b.blob(a.id, m.ID))
	if err != nil || !bytes.Equal(data, got) {
		t.Fatal("corrupt resume")
	}
}
