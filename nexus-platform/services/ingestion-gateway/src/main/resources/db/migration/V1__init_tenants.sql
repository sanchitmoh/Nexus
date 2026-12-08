CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS tenants (
    tenant_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_key VARCHAR(64) NOT NULL UNIQUE,
    display_name VARCHAR(128) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    ingestion_rate_limit_rps INTEGER NOT NULL DEFAULT 10000 CHECK (ingestion_rate_limit_rps > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DEPROVISIONING'))
);

CREATE INDEX IF NOT EXISTS idx_tenants_status ON tenants(status);
