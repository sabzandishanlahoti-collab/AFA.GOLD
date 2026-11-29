# AFA GOLD — subscription, device binding and server-side brain

## Customer flow
1. A subscription is purchased and an activation code is emailed to the customer.
2. The customer pastes the code once into AFA GOLD.
3. The app creates an EC P-256 signing key in Android Keystore. The private key is non-exportable; only the public key is sent to AFA.
4. The backend issues a random, short-lived challenge. The app signs it with the device key.
5. The backend atomically claims the subscription for that public-key thumbprint. First claim wins. A second device is rejected.
6. The app receives a revocable, short-lived session credential and then fetches account/market state and submits approved commands through the backend.

The customer does not enter a broker host, port, terminal server, symbol mapping, API token, or broker password into the activation-code field.

## Device identity policy
- Primary binding: SHA-256 thumbprint of the Android Keystore public key, not IP address, IMEI, or a readable hardware serial.
- A reinstall/key loss is treated as a new device and requires an explicit support/admin reset. Do not silently rebind.
- IP address is a risk signal only (rate limits, impossible travel, abuse alerts). Mobile carriers, VPNs and Wi-Fi routinely change IPs; IP-only locking would lock out legitimate customers.
- The backend stores subscription_id, device_thumbprint, public_key, bound_at, last_seen_at, status and audit events.
- Claim must be a database transaction with a unique active-device constraint per subscription to prevent two simultaneous first activations.
- A device reset/replacement revokes the old binding and all sessions before allowing a new claim.

## Minimum API contract (backend not deployed yet)
- POST /v1/device/challenges — activation code + public key; returns opaque challenge_id and random 32-byte nonce. Rate-limited. Never reveal whether an email/code exists beyond generic failure responses.
- POST /v1/subscriptions/claim — activation code, challenge_id, signature. Verifies challenge expiry, one-time use, signature and subscription status, then atomically binds the device.
- POST /v1/sessions/refresh — requires device proof-of-possession; rotates short-lived access credentials.
- POST /v1/sessions/revoke — revokes the current session/device.
- GET /v1/terminal/snapshot — authorized market/account/positions/history snapshot.
- POST /v1/terminal/commands — server validates subscription, device, risk gates, idempotency key and command authorization before routing.

All endpoints require TLS. Challenge lifetime should be <= 2 minutes and single-use. Access tokens should be short-lived, rotated, audience-scoped and revocable. Activation codes must be high entropy, single-use at first claim, stored hashed at rest, and never written to logs.

## Server-side brain and broker routing
The six decision engines, risk sizing, authorization gate, subscription entitlement, broker account mapping, order router and audit journal belong on AFA-controlled backend infrastructure. Android is a presentation/control client only. Each broker terminal adapter runs in an isolated worker with per-account credentials held in a server-side secrets manager. No MT5 password, bridge token, server URL or engine source is shipped in the APK.

The backend must reconcile broker-confirmed fills and persist deal history including commission, swap, fees and net P/L. Commands use idempotency keys and are not considered filled until the broker confirms execution. Close-position and close-all operations require fresh server-side position state and explicit authorization.

## Reverse-engineering and tamper resistance
- Release builds enable R8 code shrinking/obfuscation and resource shrinking.
- Keep secrets and strategy logic server-side; obfuscation is a speed bump, not secrecy.
- Android Keystore private keys are non-exportable and sign server challenges.
- Disable cleartext HTTP; use TLS and reject invalid certificates. Add certificate pinning only with a documented backup-key rotation plan to avoid bricking clients.
- Add Play Integrity (or equivalent distribution-aware attestation) as a server-side risk signal, not as the only authentication factor.
- Validate all authorization and risk constraints on the server; never trust client UI flags.
- No secrets in logs, crash reports, analytics, source, build config or APK resources.
- Signed release artifacts, protected CI secrets, dependency scanning, server audit logs, rate limits and abuse monitoring are required before public launch.

## Explicit non-claims
This repository currently contains the Android-side device-key primitive and a policy mirror only. The activation API, email delivery, database binding, session service, central trading brain, MT5 bridge, production secrets manager and server deployment are NOT implemented or live. A pasted code is not yet a real account activation until those services are deployed and connected.
