package engine

import (
	"context"
	"encoding/json"
	"testing"

	"github.com/xx-arteeem-xx/void/internal/protocol"
	bolt "go.etcd.io/bbolt"
)

func TestRelayDefaultAndMigration(t *testing.T) {
	root := t.TempDir()
	first := newClient(t, root)
	if !first.cfg.Relay {
		t.Fatal("missing default for new profile")
	}
	id := first.id
	if err := first.db.Update(func(tx *bolt.Tx) error {
		return tx.Bucket([]byte("settings")).Put([]byte("config"), []byte(`{"name":"old","relay":false,"local":true}`))
	}); err != nil {
		t.Fatal(err)
	}
	first.Close()
	upgraded := newClient(t, root)
	if upgraded.id != id || !upgraded.cfg.Relay || !upgraded.cfg.Local || upgraded.cfg.Name != "old" {
		t.Fatal("unexpected changes during migration")
	}
	var reply struct{ OK bool }
	if json.Unmarshal([]byte(upgraded.Call(`{"op":"mode","local":false,"relay":false}`)), &reply) != nil || !reply.OK {
		t.Fatal("setting rejected")
	}
	upgraded.Close()
	reopened := newClient(t, root)
	if reopened.cfg.Relay || reopened.cfg.Local || reopened.id != id {
		t.Fatal("preference lost")
	}
}
func TestNetworkChangeInvalidatesOldAttempts(t *testing.T) {
	e := newClient(t, t.TempDir())
	other := newClient(t, t.TempDir())
	p := other.id
	if err := e.addPeer(protocol.Peer{ID: p, Name: "test"}); err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(e.ctx)
	defer cancel()
	a := &attempt{ready: make(chan struct{})}
	e.mu.Lock()
	e.lan[p] = "192.0.2.1:4567"
	e.attempts[p] = a
	e.ice[p] = &negotiation{cancel: cancel}
	old := e.networkID
	e.mu.Unlock()
	e.networkChanged(p)
	select {
	case <-a.ready:
	default:
		t.Fatal("old attempt still running")
	}
	stopped := false
	e.install(old, nil, &link{peer: p, route: "lan", close: func() { stopped = true }})
	e.mu.Lock()
	defer e.mu.Unlock()
	if !stopped || ctx.Err() == nil || e.ice[p] != nil || e.lan[p] != "" || e.links[p] != nil || !e.reconnect[p] {
		t.Fatal("stale network state survived")
	}
}
