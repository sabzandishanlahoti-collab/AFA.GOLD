package activation

import (
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"errors"
	"fmt"
	"net"
	"time"
)

var (
	ErrSubscriptionInactive = errors.New("subscription is not active")
	ErrChallengeInvalid = errors.New("challenge is invalid, expired, or already used")
	ErrDeviceAlreadyBound = errors.New("subscription is bound to another device")
)

// ClaimDevice atomically validates and consumes the exact challenge nonce,
// binds the first device, and stores only a hash of the refresh token.
// Signature verification and token generation must happen before this call.
func ClaimDevice(ctx context.Context, db *sql.DB, codeDigest [32]byte, challengeID string,
	nonce []byte, thumbprint [32]byte, publicKeyDER, refreshTokenHash []byte,
	refreshExpiresAt time.Time, sourceIP string) (string, error) {
	if db == nil || challengeID == "" || len(nonce) != 32 || len(publicKeyDER) == 0 ||
		len(refreshTokenHash) != 32 || !refreshExpiresAt.After(time.Now()) {
		return "", errors.New("invalid claim parameters")
	}
	var ip any
	if sourceIP != "" {
		parsed := net.ParseIP(sourceIP)
		if parsed == nil { return "", errors.New("invalid source IP") }
		ip = parsed.String()
	}
	nonceHash := sha256.Sum256(nonce)
	tx, err := db.BeginTx(ctx, &sql.TxOptions{Isolation: sql.LevelReadCommitted})
	if err != nil { return "", fmt.Errorf("begin claim: %w", err) }
	defer tx.Rollback()

	var subscriptionID string
	err = tx.QueryRowContext(ctx, `
		SELECT id::text FROM subscriptions
		WHERE activation_code_hash = $1
		  AND status = 'active'
		  AND (starts_at IS NULL OR starts_at <= now())
		  AND (expires_at IS NULL OR expires_at > now())
		FOR UPDATE
	`, codeDigest[:]).Scan(&subscriptionID)
	if errors.Is(err, sql.ErrNoRows) { return "", ErrSubscriptionInactive }
	if err != nil { return "", fmt.Errorf("lock subscription: %w", err) }

	var consumedID string
	err = tx.QueryRowContext(ctx, `
		UPDATE device_challenges
		SET consumed_at = now()
		WHERE id = $1::uuid
		  AND subscription_id = $2::uuid
		  AND public_key_thumbprint = $3
		  AND nonce_hash = $4
		  AND consumed_at IS NULL
		  AND expires_at > now()
		RETURNING id::text
	`, challengeID, subscriptionID, hex.EncodeToString(thumbprint[:]), nonceHash[:]).Scan(&consumedID)
	if errors.Is(err, sql.ErrNoRows) { return "", ErrChallengeInvalid }
	if err != nil { return "", fmt.Errorf("consume challenge: %w", err) }

	var bindingID string
	err = tx.QueryRowContext(ctx, `
		SELECT id::text FROM device_bindings
		WHERE subscription_id = $1::uuid AND status = 'active'
		FOR UPDATE
	`, subscriptionID).Scan(&bindingID)
	switch {
	case err == nil:
		var existingThumbprint string
		if err = tx.QueryRowContext(ctx, `
			SELECT public_key_thumbprint FROM device_bindings WHERE id = $1::uuid
		`, bindingID).Scan(&existingThumbprint); err != nil {
			return "", fmt.Errorf("read existing device: %w", err)
		}
		if existingThumbprint != hex.EncodeToString(thumbprint[:]) { return "", ErrDeviceAlreadyBound }
	case errors.Is(err, sql.ErrNoRows):
		err = tx.QueryRowContext(ctx, `
			INSERT INTO device_bindings
				(subscription_id, public_key_der, public_key_thumbprint, status)
			VALUES ($1::uuid, $2, $3, 'active')
			RETURNING id::text
		`, subscriptionID, publicKeyDER, hex.EncodeToString(thumbprint[:])).Scan(&bindingID)
		if err != nil { return "", fmt.Errorf("create device binding: %w", err) }
	default:
		return "", fmt.Errorf("lock device binding: %w", err)
	}

	_, err = tx.ExecContext(ctx, `
		INSERT INTO device_sessions (device_binding_id, refresh_token_hash, expires_at)
		VALUES ($1::uuid, $2, $3)
	`, bindingID, refreshTokenHash, refreshExpiresAt.UTC())
	if err != nil { return "", fmt.Errorf("create device session: %w", err) }

	_, err = tx.ExecContext(ctx, `
		INSERT INTO security_audit_events
			(subscription_id, device_binding_id, event_type, source_ip, details)
		VALUES ($1::uuid, $2::uuid, 'device.claimed', $3::inet,
			jsonb_build_object('challenge_id', $4::text))
	`, subscriptionID, bindingID, ip, consumedID)
	if err != nil { return "", fmt.Errorf("write claim audit: %w", err) }

	if err = tx.Commit(); err != nil { return "", fmt.Errorf("commit device claim: %w", err) }
	return bindingID, nil
}
