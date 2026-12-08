CREATE TABLE IF NOT EXISTS services (
    service_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(tenant_id) ON DELETE CASCADE,
    service_name VARCHAR(128) NOT NULL,
    environment VARCHAR(32) NOT NULL DEFAULT 'prod',
    owner_email VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, service_name, environment)
);

CREATE INDEX IF NOT EXISTS idx_services_tenant_env ON services(tenant_id, environment);
