CREATE TABLE IF NOT EXISTS alert_rules (
    alert_rule_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(tenant_id) ON DELETE CASCADE,
    service_id UUID REFERENCES services(service_id) ON DELETE CASCADE,
    rule_name VARCHAR(128) NOT NULL,
    description TEXT,
    signal_type VARCHAR(16) NOT NULL,
    expression TEXT NOT NULL,
    threshold_value DOUBLE PRECISION,
    window_seconds INTEGER NOT NULL DEFAULT 300 CHECK (window_seconds > 0),
    severity VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID REFERENCES users(user_id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, rule_name),
    CHECK (signal_type IN ('TRACE', 'METRIC', 'LOG')),
    CHECK (severity IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW'))
);

CREATE INDEX IF NOT EXISTS idx_alert_rules_tenant_enabled ON alert_rules(tenant_id, enabled);
