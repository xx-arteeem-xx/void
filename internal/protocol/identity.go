package protocol

import (
	"crypto/ed25519"
	"crypto/rand"
	"crypto/tls"
	"crypto/x509"
	"encoding/base64"
	"encoding/hex"
	"errors"
	"math/big"
	"net"
	"net/url"
	"regexp"
	"strings"
	"time"

	"golang.org/x/text/cases"
	"golang.org/x/text/unicode/norm"
)

const ALPN = "struna/1"

func Token(n int) string {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	return hex.EncodeToString(b)
}
func KeyID(key ed25519.PublicKey) string { return base64.RawURLEncoding.EncodeToString(key) }
func Key(id string) (ed25519.PublicKey, error) {
	b, e := base64.RawURLEncoding.DecodeString(id)
	if e != nil || len(b) != ed25519.PublicKeySize || KeyID(b) != id {
		return nil, errors.New("неверный ключ")
	}
	return b, nil
}

var namePattern = regexp.MustCompile(`^[\p{L}\p{N}][\p{L}\p{N}_.-]{1,31}$`)

func Name(v string) (string, error) {
	v = norm.NFC.String(strings.TrimSpace(v))
	if !namePattern.MatchString(v) {
		return "", errors.New("Имя должно содержать от 2 до 32 букв, цифр или знаков _ . -")
	}
	return v, nil
}
func Fold(s string) string { return norm.NFC.String(cases.Fold().String(s)) }
func Proof(nonce, name, server string) []byte {
	return []byte("Struna directory v1\x00" + nonce + "\x00" + name + "\x00" + server)
}

type Invite struct{ Host, ID string }

func ParseInvite(s string) (Invite, error) {
	u, e := url.Parse(strings.TrimSpace(s))
	if e == nil && (u.Scheme == "void" || u.Scheme == "struna") && u.User == nil && u.RawQuery == "" && u.Fragment == "" {
		if _, port, x := net.SplitHostPort(u.Host); x == nil && port != "" && u.Hostname() != "" {
			id := strings.TrimPrefix(u.Path, "/")
			if _, x = Key(id); x == nil {
				return Invite{u.Host, id}, nil
			}
		}
	}
	return Invite{}, errors.New("Вставьте полную ссылку void:// из окна сервера")
}
func Certificate(key ed25519.PrivateKey) (tls.Certificate, error) {
	serial, err := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 126))
	if err != nil {
		return tls.Certificate{}, err
	}
	t := &x509.Certificate{SerialNumber: serial, NotBefore: time.Now().Add(-24 * time.Hour), NotAfter: time.Now().AddDate(15, 0, 0), KeyUsage: x509.KeyUsageDigitalSignature, ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageClientAuth, x509.ExtKeyUsageServerAuth}, BasicConstraintsValid: true}
	der, e := x509.CreateCertificate(rand.Reader, t, t, key.Public(), key)
	return tls.Certificate{Certificate: [][]byte{der}, PrivateKey: key}, e
}
func PeerID(s tls.ConnectionState) string {
	if len(s.PeerCertificates) != 1 {
		return ""
	}
	pub, ok := s.PeerCertificates[0].PublicKey.(ed25519.PublicKey)
	if !ok {
		return ""
	}
	return KeyID(pub)
}

// Peers use pinned, self-issued Ed25519 certificates. TLS verifies possession of the key.
func Secure(cert tls.Certificate, server bool, allow func(string) bool) *tls.Config {
	c := &tls.Config{Certificates: []tls.Certificate{cert}, MinVersion: tls.VersionTLS13, NextProtos: []string{ALPN}, SessionTicketsDisabled: true, InsecureSkipVerify: true, VerifyConnection: func(s tls.ConnectionState) error {
		id := PeerID(s)
		if id == "" || !allow(id) {
			return errors.New("неизвестный ключ собеседника")
		}
		return nil
	}}
	if server {
		c.ClientAuth = tls.RequireAnyClientCert
	}
	return c
}

type Peer struct {
	ID     string `json:"id"`
	Name   string `json:"name"`
	Online bool   `json:"online,omitempty"`
}
type Signal struct {
	T         string `json:"t"`
	Ref       string `json:"ref,omitempty"`
	ID        string `json:"id,omitempty"`
	Name      string `json:"name,omitempty"`
	Nonce     string `json:"nonce,omitempty"`
	Sig       []byte `json:"sig,omitempty"`
	Query     string `json:"query,omitempty"`
	Peers     []Peer `json:"peers,omitempty"`
	Peer      *Peer  `json:"peer,omitempty"`
	To        string `json:"to,omitempty"`
	From      string `json:"from,omitempty"`
	Session   string `json:"session,omitempty"`
	Ufrag     string `json:"ufrag,omitempty"`
	Pass      string `json:"pass,omitempty"`
	Candidate string `json:"candidate,omitempty"`
	Error     string `json:"error,omitempty"`
	Relay     bool   `json:"relay,omitempty"`
	TurnUser  string `json:"turnUser,omitempty"`
	TurnPass  string `json:"turnPass,omitempty"`
}
