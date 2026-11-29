package activation

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/base64"
	"errors"
	"fmt"
	"time"
)

const DeviceChallengeTTL = 2 * time.Minute

type DeviceChallenge struct {
	ID string
	Nonce string
	ExpiresAt time.Time
}

// CreateDeviceChallenge creates a short-lived, single-use challenge for an
// active subscription. The raw activation code and nonce are never stored.
func CreateDeviceChallenge(ctx context.Context, db *sql.DB, codeDigest [32]byte, thumbprint [32]byte) (DeviceChallenge, error) {
	if db == nil { return DeviceChallenge{}, errors.New("database unavailable") }
	nonce := make([]byte, 32)
	if _, err := rand.Read(nonce); err != nil { return DeviceChallenge{}, fmt.Errorf("generate challenge nonce: %w", err) }
	nonceHash := sha256.Sum256(nonce)
	expires := time.Now().UTC().Add(DeviceChallengeTTL)

	var id string
	err := db.QueryRowContext(ctx, `
		INSERT INTO device_challenges
			(subscription_id, public_key_thumbprint, nonce_hash, expires_at)
		SELECT id, $2, $3, $4
		FROM subscriptions
		WHERE activation_code_hash = $1
		  AND status = 'active'
		  AND (starts_at IS NULL OR starts_at <= now())
		  AND (expires_at IS NULL OR expires_at > now())
		RETURNING id::text
	`, codeDigest[:], fmt.Sprintf("%x", thumbprint[:]), nonceHash[:], expires).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) { return DeviceChallenge{}, ErrSubscriptionInactive }
	if err != nil { return DeviceChallenge{}, fmt.Errorf("create device challenge: %w", err) }
	return DeviceChallenge{ID:id, Nonce:base64.RawURLEncoding.EncodeToString(nonce), ExpiresAt:expires}, nil
}

// VerifyClaimProof validates the client's nonce-bound ECDSA proof and returns
// canonical public-key material for the transactional claim operation.
func VerifyClaimProof(publicKeyBase64, challengeID, nonceBase64, signatureBase64 string) ([32]byte, []byte, []byte, error) {
	var zero [32]byte
	key, canonical, err := ParseDevicePublicKey(publicKeyBase64)
	if err != nil { return zero, nil, nil, err }
	nonce, err := base64.RawURLEncoding.DecodeString(nonceBase64)
	if err != nil || len(nonce) != 32 { return zero, nil, nil, ErrChallengeInvalid }
	signature, err := base64.StdEncoding.DecodeString(signatureBase64)
	if err != nil { return zero, nil, nil, ErrInvalidSignature }
	message, err := ChallengeMessage(challengeID, nonce)
	if err != nil { return zero, nil, nil, err }
	if err := VerifyDeviceSignature(key, message, signature); err != nil { return zero, nil, nil, err }
	return DeviceThumbprint(canonical), canonical, nonce, nil
}
