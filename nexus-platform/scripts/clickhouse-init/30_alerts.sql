CREATE TABLE IF NOT EXISTS nexus.alerts
(
    alert_id        UUID,
    incident_id     Nullable(UUID),
    tenant_id       LowCardinality(String)   CODEC(ZSTD(3)),
    service_id      String                   CODEC(ZSTD(3)),
    severity        Enum8('critical' = 1, 'high' = 2, 'medium' = 3, 'low' = 4),
    severity_score  Float32                  CODEC(Gorilla),
    blast_radius    Float32                  CODEC(Gorilla),
    state           Enum8('open' = 1, 'acknowledged' = 2, 'resolved' = 3, 'suppressed' = 4, 'correlated' = 5),
    created_at      DateTime64(3)            CODEC(DoubleDelta, ZSTD(3)),
    resolved_at     Nullable(DateTime64(3))  CODEC(DoubleDelta, ZSTD(3)),
    root_cause      Nullable(String)         CODEC(ZSTD(9)),
    runbook_url     Nullable(String)         CODEC(ZSTD(3)),
    audit_tx_id     Nullable(String)         CODEC(ZSTD(3))
)
ENGINE = ReplacingMergeTree(created_at)
ORDER BY (tenant_id, created_at, alert_id)
SETTINGS index_granularity = 8192;
