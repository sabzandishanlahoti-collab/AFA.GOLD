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

const (
	AccessTokenTTL = 10 * time.Minute
	RefreshTokenBytes = 32
)

// NewOpaqueToken returns a high-entropy bearer token and its at-rest SHA-256 hash.
// Persist only the hash; return the raw value to the client once over TLS.
func NewOpaqueToken() (string, [32]byte, error) {
	var zero [32]byte
	raw := make([]byte, RefreshTokenBytes)
	if _, err := rand.Read(raw); err != nil { return "", zero, fmt.Errorf("generate session token: %w", err) }
	token := base64.RawURLEncoding.EncodeToString(raw)
	return token, sha256.Sum256([]byte(token)), nil
}

var ErrSessionInvalid = errors.New("session is invalid, expired, or revoked")

// RotateRefreshSession atomically consumes the previous refresh-token hash and
// inserts its replacement. Concurrent reuse of one token can succeed only once.
func RotateRefreshSession(ctx context.Context, db *sql.DB, oldHash, newHash []byte, newExpiry time.Time) (string, error) {
	if db == nil || len(oldHash) != 32 || len(newHash) != 32 || newExpiry.IsZero() || !newExpiry.After(time.Now()) {
		return "", errors.New("invalid refresh rotation parameters")
	}
	tx, err := db.BeginTx(ctx, &sql.TxOptions{Isolation: sql.LevelReadCommitted})
	if err != nil { return "", fmt.Errorf("begin refresh rotation: %w", err) }
	defer tx.Rollback()

	var sessionID, bindingID string
	err = tx.QueryRowContext(ctx, `
		SELECT id::text, device_binding_id::text
		FROM device_sessions
		WHERE refresh_token_hash = $1
		  AND revoked_at IS NULL
		  AND expires_at > now()
		FOR UPDATE
	`, oldHash).Scan(&sessionID, &bindingID)
	if errors.Is(err, sql.ErrNoRows) { return "", ErrSessionInvalid }
	if err != nil { return "", fmt.Errorf("lock refresh session: %w", err) }

	result, err := tx.ExecContext(ctx, `
		UPDATE device_sessions SET revoked_at = now()
		WHERE id = $1::uuid AND revoked_at IS NULL
	`, sessionID)
	if err != nil { return "", fmt.Errorf("consume old refresh token: %w", err) }
	changed, err := result.RowsAffected()
	if err != nil { return "", fmt.Errorf("check refresh rotation: %w", err) }
	if changed != 1 { return "", ErrSessionInvalid }

	_, err = tx.ExecContext(ctx, `
		INSERT INTO device_sessions (device_binding_id, refresh_token_hash, expires_at)
		VALUES ($1::uuid, $2, $3)
	`, bindingID, newHash, newExpiry.UTC())
	if err != nil { return "", fmt.Errorf("store rotated refresh token: %w", err) }

	if err = tx.Commit(); err != nil { return "", fmt.Errorf("commit refresh rotation: %w", err) }
	return bindingID, nil
}

// RevokeRefreshSession revokes a session by its presented token hash.
func RevokeRefreshSession(ctx context.Context, db *sql.DB, tokenHash []byte) error {
	if db == nil || len(tokenHash) != 32 { return errors.New("invalid revoke parameters") }
	result, err := db.ExecContext(ctx, `
		UPDATE device_sessions SET revoked_at = now()
		WHERE refresh_token_hash = $1 AND revoked_at IS NULL
	`, tokenHash)
	if err != nil { return fmt.Errorf("revoke refresh session: %w", err) }
	_, err = result.RowsAffected()
	return err
}
