-- Append-only event store for the alert-engine aggregate (event sourcing).
-- alert_id / tenant_id are TEXT (not UUID FKs): the log records what happened
-- in the stream pipeline regardless of whether a tenant/service row is registered.
CREATE TABLE IF NOT EXISTS alert_events (
    sequence_no BIGSERIAL PRIMARY KEY,
    alert_id TEXT NOT NULL,
    tenant_id TEXT NOT NULL,
    version INTEGER NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_alert_events_stream UNIQUE (alert_id, version),
    CHECK (version > 0)
);

CREATE INDEX IF NOT EXISTS idx_alert_events_stream ON alert_events(alert_id, version);
CREATE INDEX IF NOT EXISTS idx_alert_events_tenant_time ON alert_events(tenant_id, recorded_at);
