# AFA GOLD server foundation

This folder contains the first backend contract and PostgreSQL schema draft. It is not a running server.

## Files
- `openapi.yaml`: activation challenge, one-device claim, session rotation, snapshot and command endpoints.
- `db/migrations/001_subscription_security.sql`: subscription, device binding, challenge, session and audit tables.

## Required implementation order
1. Provision backend, PostgreSQL, secrets manager, TLS domain and transactional email provider.
2. Implement activation-code issuance: cryptographically random code, store only a slow hash/HMAC, email it to the purchaser, never log it.
3. Implement challenge/claim transaction exactly as documented; enforce one active binding per subscription.
4. Implement session proof-of-possession and rotation/revocation.
5. Add admin-only audited device reset; revoke old sessions before rebind.
6. Implement broker workers and server-side trading brain only after entitlement/session enforcement is live.

## Operational security
- IP is an abuse signal and rate-limit dimension, not the device identity.
- Use generic activation errors, per-code/email/IP throttles and abuse alerts.
- Never put secrets in APK, Git, logs, analytics or crash reports.
- Require TLS, database encryption/backups, least-privilege service identities, secret rotation and audit retention.
- Trading commands require server-side risk/engine checks, idempotency and broker-confirmed fills.
- Do not use the example.invalid URL. Configure a real domain only after infrastructure is purchased and deployed.

No API, email delivery, database, broker adapter or server is live as a result of these contract files.
