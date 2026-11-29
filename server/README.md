# AFA GOLD server foundation

This folder contains the backend API contract, PostgreSQL schema draft, tested cryptographic primitives and an atomic device-claim repository function. It is not a running or deployable production server.

## Files
- `openapi.yaml`: activation challenge, one-device claim, session rotation, snapshot and command endpoints.
- `db/migrations/001_subscription_security.sql`: subscription, device binding, challenge, session and audit tables.
- `internal/activation/crypto.go`: activation-code HMAC digest, P-256 public-key parsing, device thumbprint and domain-separated challenge-signature verification.
- `internal/activation/postgres_claim.go`: SQL transaction that locks the subscription, consumes a one-use challenge, enforces one active device, stores a hashed refresh token and writes an audit event atomically.

## Required implementation order
1. Provision backend, PostgreSQL, secrets manager, TLS domain and transactional email provider.
2. Implement activation-code issuance: cryptographically random code, store only a keyed digest, email it to the purchaser, never log it.
3. Create and verify short-lived device challenges; verify the P-256 signature before calling `ClaimDevice`.
4. Wire `ClaimDevice` to HTTP handlers, rate limits, generic errors and admin-only audited device reset.
5. Implement proof-of-possession session rotation/revocation.
6. Implement broker workers and server-side trading brain only after entitlement/session enforcement is live.

## Atomic claim contract
- Caller supplies the 32-byte HMAC code digest, the already-verified challenge ID, canonical key thumbprint, DER public key and a 32-byte hash of a freshly generated refresh token.
- The function serializes claims on the subscription row, checks entitlement, consumes the challenge once, rejects a different active device, and writes binding/session/audit in one transaction.
- Any failure rolls back the challenge consumption and all writes. The partial unique index remains a final race-condition guard.
- Signature verification and cryptographically secure token generation are deliberately outside the transaction; raw activation and refresh tokens are never stored.

## Security notes
- Code digest uses HMAC-SHA256; its pepper must be a high-entropy secret from a secret manager. Never commit it.
- Device public keys are restricted to ECDSA P-256 and signatures are verified over a domain-separated challenge message.
- IP is an abuse signal and rate-limit dimension, not device identity.
- Never put secrets in APK, Git, logs, analytics or crash reports. Require TLS, database encryption/backups, least-privilege service identities, secret rotation and audit retention.
- Trading commands require server-side risk/engine checks, idempotency and broker-confirmed fills.
- Do not use the example.invalid URL. Configure a real domain only after infrastructure is purchased and deployed.

No API, email delivery, database, broker adapter or server is live as a result of these files.
