-- Fold checkpoint for the alert-engine aggregate: current AlertState per alert.
-- Lets AlertQueryService.openAlerts() read an indexed row set instead of
-- replaying every event stream. Rebuilt from alert_events on demand.
CREATE TABLE IF NOT EXISTS alert_snapshots (
    alert_id TEXT PRIMARY KEY,
    tenant_id TEXT NOT NULL,
    version INTEGER NOT NULL,
    state JSONB NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (version > 0)
);

-- Partial index: openAlerts() only ever scans OPEN/ACKNOWLEDGED alerts.
CREATE INDEX IF NOT EXISTS idx_alert_snapshots_open ON alert_snapshots(tenant_id)
    WHERE (state->>'status') IN ('OPEN', 'ACKNOWLEDGED');
