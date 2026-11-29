package activation

import (
	"crypto/ecdsa"
	"crypto/hmac"
	"crypto/sha256"
	"crypto/x509"
	"encoding/asn1"
	"encoding/base64"
	"errors"
	"fmt"
	"math/big"
	"regexp"
)

var activationCodePattern = regexp.MustCompile(`^AFA1-[A-Z2-9]{5}-[A-Z2-9]{5}-[A-Z2-9]{5}-[A-Z2-9]{5}$`)

var (
	ErrInvalidCode = errors.New("invalid activation code")
	ErrInvalidKey = errors.New("invalid device public key")
	ErrInvalidSignature = errors.New("invalid device signature")
)

// CodeDigest returns a keyed digest suitable for storage and lookup.
// pepper must come from a secret manager and must never be committed or logged.
func CodeDigest(code string, pepper []byte) ([32]byte, error) {
	if !activationCodePattern.MatchString(code) || len(pepper) < 32 {
		return [32]byte{}, ErrInvalidCode
	}
	mac := hmac.New(sha256.New, pepper)
	_, _ = mac.Write([]byte("AFA-GOLD-ACTIVATION-CODE-v1\x00"))
	_, _ = mac.Write([]byte(code))
	var digest [32]byte
	copy(digest[:], mac.Sum(nil))
	return digest, nil
}

// ParseDevicePublicKey accepts a base64 DER SubjectPublicKeyInfo P-256 key.
func ParseDevicePublicKey(encoded string) (*ecdsa.PublicKey, []byte, error) {
	der, err := base64.StdEncoding.DecodeString(encoded)
	if err != nil {
		return nil, nil, ErrInvalidKey
	}
	parsed, err := x509.ParsePKIXPublicKey(der)
	if err != nil {
		return nil, nil, ErrInvalidKey
	}
	key, ok := parsed.(*ecdsa.PublicKey)
	if !ok || key.Curve.Params().Name != "P-256" {
		return nil, nil, ErrInvalidKey
	}
	canonical, err := x509.MarshalPKIXPublicKey(key)
	if err != nil {
		return nil, nil, ErrInvalidKey
	}
	return key, canonical, nil
}

// DeviceThumbprint is SHA-256 over canonical DER SubjectPublicKeyInfo.
func DeviceThumbprint(canonicalDER []byte) [32]byte {
	return sha256.Sum256(canonicalDER)
}

// ChallengeMessage binds the signature to this API, challenge ID and nonce.
// The caller must enforce nonce entropy, single use and expiry transactionally.
func ChallengeMessage(challengeID string, nonce []byte) ([]byte, error) {
	if challengeID == "" || len(challengeID) > 128 || len(nonce) != 32 {
		return nil, errors.New("invalid challenge context")
	}
	return []byte(fmt.Sprintf("AFA-GOLD-DEVICE-CLAIM-v1\n%s\n%s", challengeID, base64.RawURLEncoding.EncodeToString(nonce))), nil
}

func VerifyDeviceSignature(key *ecdsa.PublicKey, message, signatureDER []byte) error {
	if key == nil || len(message) == 0 || len(signatureDER) == 0 || len(signatureDER) > 144 {
		return ErrInvalidSignature
	}
	var sig struct {
		R, S *big.Int
	}
	rest, err := asn1.Unmarshal(signatureDER, &sig)
	if err != nil || len(rest) != 0 || sig.R == nil || sig.S == nil {
		return ErrInvalidSignature
	}
	digest := sha256.Sum256(message)
	if !ecdsa.Verify(key, digest[:], sig.R, sig.S) {
		return ErrInvalidSignature
	}
	return nil
}
