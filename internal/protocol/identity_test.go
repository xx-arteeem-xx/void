package protocol

import (
	"strings"
	"testing"
)

func TestInvite(t *testing.T) {
	id := KeyID(make([]byte, 32))
	for _, scheme := range []string{"void", "struna"} {
		inv, err := ParseInvite(scheme + "://example.org:47831/" + id)
		if err != nil || inv.Host != "example.org:47831" || inv.ID != id {
			t.Fatal(scheme, err)
		}
	}
	for _, raw := range []string{"http://example.org:1/" + id, "void://example.org/" + id, "void://user@example.org:1/" + id, "void://example.org:1/" + strings.Repeat("x", 20), "void://example.org:1/" + id + "?x=1"} {
		if _, err := ParseInvite(raw); err == nil {
			t.Error(raw)
		}
	}
}
