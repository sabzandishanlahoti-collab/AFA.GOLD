-- PostgreSQL schema draft for AFA subscription service.
-- Apply only after review, backup, and production database provisioning.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE subscriptions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_email TEXT NOT NULL,
    activation_code_hash BYTEA NOT NULL UNIQUE,
    status TEXT NOT NULL CHECK (status IN ('pending','active','expired','revoked')),
    starts_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (expires_at IS NULL OR starts_at IS NULL OR expires_at > starts_at)
);

-- A subscription may have at most one active device binding.
CREATE TABLE device_bindings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subscription_id UUID NOT NULL REFERENCES subscriptions(id),
    public_key_der BYTEA NOT NULL,
    public_key_thumbprint CHAR(64) NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('active','revoked')),
    bound_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    UNIQUE (subscription_id, public_key_thumbprint)
);
CREATE UNIQUE INDEX one_active_device_per_subscription
    ON device_bindings(subscription_id) WHERE status = 'active';

CREATE TABLE device_challenges (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subscription_id UUID NOT NULL REFERENCES subscriptions(id),
    public_key_thumbprint CHAR(64) NOT NULL,
    nonce_hash BYTEA NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX device_challenges_expiry_idx ON device_challenges(expires_at);

CREATE TABLE device_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    device_binding_id UUID NOT NULL REFERENCES device_bindings(id),
    refresh_token_hash BYTEA NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ
);

CREATE TABLE security_audit_events (
    id BIGSERIAL PRIMARY KEY,
    subscription_id UUID REFERENCES subscriptions(id),
    device_binding_id UUID REFERENCES device_bindings(id),
    event_type TEXT NOT NULL,
    source_ip INET,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX security_audit_subscription_time_idx
    ON security_audit_events(subscription_id, created_at DESC);

-- Atomic claim transaction requirements for the API implementation:
-- 1) SELECT subscription FOR UPDATE by activation_code_hash.
-- 2) Verify active entitlement and one-time unexpired challenge, consume challenge.
-- 3) If an active device exists, permit only exact public-key thumbprint match.
-- 4) Otherwise INSERT active binding; the partial unique index serializes races.
-- 5) Insert hashed refresh token and audit event in the same transaction.
-- Any failure rolls back the entire transaction. Never store raw activation or refresh tokens.
-- Do not store broker passwords in these tables; use a dedicated secrets manager.
