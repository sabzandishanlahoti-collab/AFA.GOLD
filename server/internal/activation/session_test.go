package activation

import (
	"crypto/sha256"
	"encoding/base64"
	"testing"
)

func TestNewOpaqueTokenIsRandomAndHashMatches(t *testing.T) {
	first, firstHash, err := NewOpaqueToken()
	if err != nil { t.Fatal(err) }
	second, secondHash, err := NewOpaqueToken()
	if err != nil { t.Fatal(err) }
	if first == second || firstHash == secondHash { t.Fatal("session tokens must be unique") }
	raw, err := base64.RawURLEncoding.DecodeString(first)
	if err != nil || len(raw) != RefreshTokenBytes { t.Fatal("token must contain 32 random bytes") }
	if firstHash != sha256.Sum256([]byte(first)) { t.Fatal("stored hash does not match presented token") }
}
