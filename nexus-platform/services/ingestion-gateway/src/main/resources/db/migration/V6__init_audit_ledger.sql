CREATE TABLE IF NOT EXISTS audit_ledger (
    audit_event_id BIGSERIAL PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(tenant_id) ON DELETE CASCADE,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id UUID,
    action VARCHAR(64) NOT NULL,
    actor_user_id UUID REFERENCES users(user_id) ON DELETE SET NULL,
    payload JSONB NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    prev_hash CHAR(64) NOT NULL,
    chain_hash CHAR(64) NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (char_length(payload_hash) = 64),
    CHECK (char_length(prev_hash) = 64),
    CHECK (char_length(chain_hash) = 64)
);

CREATE INDEX IF NOT EXISTS idx_audit_ledger_tenant_time ON audit_ledger(tenant_id, recorded_at);
CREATE INDEX IF NOT EXISTS idx_audit_ledger_payload ON audit_ledger USING GIN(payload);
