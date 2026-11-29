# AFA GOLD server foundation

Backend implementation is not deployed or production-ready.

## Runtime scaffold
- `cmd/server`: executable HTTP service, PostgreSQL connection via pgx, bounded server timeouts, graceful shutdown.
- `GET /healthz`: simple process-health endpoint.
- Startup checks `DATABASE_URL` and `AFA_ACTIVATION_PEPPER` (minimum 32 bytes), pings PostgreSQL, and applies the embedded initial schema.
- `/v1/device/challenges` and `/v1/subscriptions/claim`: activation handlers.

## Run locally
From the `server` directory, provide a PostgreSQL DSN and a high-entropy pepper (at least 32 bytes), then run `go run ./cmd/server`. Do not use real customer data for local tests. Do not expose the service publicly without TLS, trusted proxy configuration, edge rate limiting, secret management and operational monitoring.

## Remaining production work
- Schema migration versioning and deployment-safe migration tooling; automatic startup schema application is a scaffold and must be replaced or tightly controlled in production.
- Refresh HTTP endpoints with device proof-of-possession, access-token issuance/validation and revocation.
- Activation-code issuance and email delivery, admin device reset, monitoring and abuse controls.
- Broker workers, terminal snapshots/commands and server-side trading logic.
- Integration tests against a provisioned PostgreSQL service and deployment review.

The server does not yet issue codes, email customers, connect to a broker or execute trading decisions.
