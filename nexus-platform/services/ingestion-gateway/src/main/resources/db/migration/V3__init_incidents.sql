CREATE TABLE IF NOT EXISTS incidents (
    incident_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(tenant_id) ON DELETE CASCADE,
    service_id UUID REFERENCES services(service_id) ON DELETE SET NULL,
    severity VARCHAR(16) NOT NULL,
    state VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    title VARCHAR(255) NOT NULL,
    summary TEXT,
    root_cause_summary TEXT,
    opened_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    acknowledged_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    CHECK (severity IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    CHECK (state IN ('OPEN', 'ACKNOWLEDGED', 'RESOLVED', 'SUPPRESSED'))
);

CREATE INDEX IF NOT EXISTS idx_incidents_lookup ON incidents(tenant_id, state, severity);
