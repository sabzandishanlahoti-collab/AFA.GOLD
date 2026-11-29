# AFA GOLD server foundation

This folder contains a tested backend foundation and first-claim HTTP handler code. It is not a running or deployable production server.

## Implemented
- `openapi.yaml`: API contract for activation, device claim, session, terminal snapshot and trading commands.
- `db/migrations/001_subscription_security.sql`: PostgreSQL tables for subscriptions, device bindings, one-use challenges, sessions and audit events.
- `internal/activation/crypto.go`: HMAC-SHA256 activation-code digest, P-256 key parsing, device thumbprint and domain-separated signature verification.
- `internal/activation/postgres_challenge.go`: 32-byte cryptographic nonce creation; only its SHA-256 hash is stored; two-minute expiry.
- `internal/activation/postgres_claim.go`: atomic subscription lock, exact challenge/nonce consumption, one-device enforcement, hashed refresh-token persistence and audit event.
- `internal/activation/session.go`: opaque random refresh-token generation, hash-at-rest helper, atomic refresh rotation and revocation repository functions.
- `internal/activation/http.go`: POST handlers for challenge and first claim, strict bounded JSON parsing, generic responses, security headers and a bounded per-process IP rate limiter.
- Unit tests cover crypto, token generation, malformed HTTP input, method handling and rate limiting.

## Required before production
1. Provision backend hosting, PostgreSQL, secrets manager, TLS domain and transactional email provider.
2. Add a real PostgreSQL driver and application entry point; wire configuration without committing secrets.
3. Put a distributed rate limiter/API gateway in front of every instance. The included limiter is process-local and is only defense-in-depth.
4. Implement activation-code issuance and email delivery: cryptographically random codes, store only keyed digests, send once, never log.
5. Implement refresh HTTP flow with device proof-of-possession, access-token issuance/validation and revocation endpoints. Repository primitives alone do not provide this complete protocol.
6. Add admin-only audited device reset and operational monitoring.
7. Implement broker workers and server-side trading brain only after entitlement/session enforcement is deployed and tested.

## Atomic claim contract
- The HTTP handler verifies a P-256 signature over the challenge ID and exact nonce.
- The transaction independently checks the nonce hash, subscription, expiry, one-time use and device thumbprint before persisting a binding and hashed refresh credential.
- A different active device is rejected. Any failed claim rolls back all database writes.
- The raw refresh token is returned once over TLS and is never stored in PostgreSQL.

## Security and deployment notes
- Activation-code HMAC pepper must be high entropy and loaded from a secret manager.
- IP is an abuse/rate-limit signal, not the device identity. Never trust arbitrary forwarded-IP headers unless a trusted proxy strips and rewrites them.
- The included in-process limiter is bounded to 10,000 client entries but is not a substitute for distributed rate limiting.
- Require TLS, database encryption/backups, least-privilege service identities, secret rotation and audit retention.
- Never put secrets, broker credentials or trading decision logic in the APK, Git, logs, analytics or crash reports.
- Trading commands require server-side authorization/risk checks, idempotency and broker-confirmed fills.
- Do not use the example.invalid URL. Configure a real domain only after infrastructure is purchased and deployed.

No API, email delivery, database, broker adapter or server is live as a result of these files.
