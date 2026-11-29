package activation

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"testing"
)

func TestCodeDigestValidatesAndKeysDigest(t *testing.T) {
	pepper := make([]byte, 32)
	for i := range pepper { pepper[i] = byte(i + 1) }
	code := "AFA1-23456-ABCDE-FGHIJ-KLMNP"
	first, err := CodeDigest(code, pepper)
	if err != nil { t.Fatalf("valid code rejected: %v", err) }
	second, err := CodeDigest(code, append([]byte(nil), pepper...))
	if err != nil || first != second { t.Fatal("digest is not deterministic") }
	other, _ := CodeDigest(code, []byte("different pepper with enough entropy 123456789"))
	if first == other { t.Fatal("digest must be keyed") }
	if _, err := CodeDigest("not-a-code", pepper); err == nil { t.Fatal("malformed code accepted") }
	if _, err := CodeDigest(code, []byte("short")); err == nil { t.Fatal("short pepper accepted") }
}

func TestParseKeyAndVerifyBoundChallenge(t *testing.T) {
	private, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil { t.Fatal(err) }
	der, err := x509.MarshalPKIXPublicKey(&private.PublicKey)
	if err != nil { t.Fatal(err) }
	key, canonical, err := ParseDevicePublicKey(base64.StdEncoding.EncodeToString(der))
	if err != nil { t.Fatal(err) }
	if DeviceThumbprint(der) != DeviceThumbprint(canonical) { t.Fatal("thumbprint not canonical") }

	nonce := make([]byte, 32)
	if _, err := rand.Read(nonce); err != nil { t.Fatal(err) }
	message, err := ChallengeMessage("challenge-123", nonce)
	if err != nil { t.Fatal(err) }
	digest := sha256.Sum256(message)
	signature, err := ecdsa.SignASN1(rand.Reader, private, digest[:])
	if err != nil { t.Fatal(err) }
	if err := VerifyDeviceSignature(key, message, signature); err != nil { t.Fatalf("signature rejected: %v", err) }
	message[0] ^= 1
	if err := VerifyDeviceSignature(key, message, signature); err == nil { t.Fatal("tampered challenge accepted") }
}

func TestRejectsNonP256AndMalformedChallenge(t *testing.T) {
	key, err := ecdsa.GenerateKey(elliptic.P384(), rand.Reader)
	if err != nil { t.Fatal(err) }
	der, err := x509.MarshalPKIXPublicKey(&key.PublicKey)
	if err != nil { t.Fatal(err) }
	if _, _, err := ParseDevicePublicKey(base64.StdEncoding.EncodeToString(der)); err == nil { t.Fatal("non-P256 key accepted") }
	if _, err := ChallengeMessage("id", []byte("short")); err == nil { t.Fatal("short nonce accepted") }
}

func DeviceThumbprint(der []byte) [32]byte { return sha256.Sum256(der) }
