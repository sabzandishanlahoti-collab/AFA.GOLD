# AFA GOLD server foundation

This folder contains the backend API contract, PostgreSQL schema draft and tested cryptographic primitives. It is not a running or deployable production server.

## Files
- `openapi.yaml`: activation challenge, one-device claim, session rotation, snapshot and command endpoints.
- `db/migrations/001_subscription_security.sql`: subscription, device binding, challenge, session and audit tables.
- `internal/activation/crypto.go`: activation-code HMAC digest, P-256 public-key parsing, device thumbprint and domain-separated challenge-signature verification.

## Required implementation order
1. Provision backend, PostgreSQL, secrets manager, TLS domain and transactional email provider.
2. Implement activation-code issuance: cryptographically random code, store only a keyed digest, email it to the purchaser, never log it.
3. Implement a PostgreSQL repository that atomically consumes a one-use challenge and claims one device per subscription. The unique active-device index is a final race-condition guard.
4. Implement HTTP handlers, rate limits, generic errors and admin-only audited device reset.
5. Implement proof-of-possession session rotation/revocation.
6. Implement broker workers and server-side trading brain only after entitlement/session enforcement is live.

## Security notes
- Code digest uses HMAC-SHA256; its pepper must be a high-entropy secret from a secret manager. Never commit it.
- Device public keys are restricted to ECDSA P-256 and signatures are verified over a domain-separated challenge message.
- The caller/repository must still enforce challenge expiry, one-time consumption, atomic binding and subscription status. These primitives do not replace those controls.
- IP is an abuse signal and rate-limit dimension, not device identity.
- Never put secrets in APK, Git, logs, analytics or crash reports. Require TLS, database encryption/backups, least-privilege service identities, secret rotation and audit retention.
- Trading commands require server-side risk/engine checks, idempotency and broker-confirmed fills.
- Do not use the example.invalid URL. Configure a real domain only after infrastructure is purchased and deployed.

No API, email delivery, database, broker adapter or server is live as a result of these files.
