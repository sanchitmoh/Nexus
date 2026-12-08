-- =============================================================================
-- NexusObserver ClickHouse Schema — CODEC-Optimized for Observability Workloads
-- Provides 4-8× compression vs default codecs
-- =============================================================================

CREATE DATABASE IF NOT EXISTS nexus;

-- ---------------------------------------------------------------------------
-- Traces — primary telemetry store
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS nexus.traces (
    tenant_id         LowCardinality(String) CODEC(ZSTD(3)),
    trace_id          String                 CODEC(ZSTD(3)),
    span_id           String                 CODEC(ZSTD(3)),
    parent_span_id    Nullable(String)       CODEC(ZSTD(3)),
    service_name      LowCardinality(String) CODEC(ZSTD(3)),
    operation_name    String                 CODEC(ZSTD(3)),
    start_time        DateTime64(9)          CODEC(DoubleDelta, ZSTD(3)),
    duration_ns       UInt64                 CODEC(T64, ZSTD(3)),
    status_code       UInt8                  CODEC(T64, ZSTD(3)),
    http_status       Nullable(UInt16)       CODEC(T64, ZSTD(3)),
    error             UInt8                  CODEC(T64, ZSTD(3)),
    sampling_decision LowCardinality(String) CODEC(ZSTD(3)),
    attributes        Map(String, String)    CODEC(ZSTD(9)),
    resource_attrs    Map(String, String)    CODEC(ZSTD(9)),
    INDEX idx_trace_id trace_id TYPE bloom_filter GRANULARITY 1,
    INDEX idx_service  service_name TYPE bloom_filter GRANULARITY 1,
    INDEX idx_error    error TYPE minmax GRANULARITY 1
) ENGINE = MergeTree()
PARTITION BY (tenant_id, toYYYYMMDD(start_time))
ORDER BY (tenant_id, service_name, start_time, trace_id)
TTL start_time + INTERVAL 7 DAY
SETTINGS index_granularity = 8192;

-- ---------------------------------------------------------------------------
-- Metrics — time-series store
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS nexus.metrics (
    tenant_id         LowCardinality(String) CODEC(ZSTD(3)),
    metric_name       LowCardinality(String) CODEC(ZSTD(3)),
    timestamp         DateTime64(3)          CODEC(DoubleDelta, ZSTD(3)),
    value             Float64                CODEC(Gorilla, ZSTD(3)),
    metric_type       Enum8('gauge'=1,'counter'=2,'histogram'=3,'summary'=4) CODEC(T64),
    labels            Map(String, String)    CODEC(ZSTD(9)),
    exemplar_trace_id Nullable(String)       CODEC(ZSTD(3))
) ENGINE = MergeTree()
PARTITION BY (tenant_id, toYYYYMM(timestamp))
ORDER BY (tenant_id, metric_name, timestamp)
TTL timestamp + INTERVAL 90 DAY
SETTINGS index_granularity = 8192;

-- ---------------------------------------------------------------------------
-- Alerts — CQRS read model (ReplacingMergeTree for state updates)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS nexus.alerts (
    alert_id          UUID,
    incident_id       Nullable(UUID),
    tenant_id         LowCardinality(String) CODEC(ZSTD(3)),
    service_id        String                 CODEC(ZSTD(3)),
    severity          Enum8('critical'=1,'high'=2,'medium'=3,'low'=4),
    severity_score    Float32                CODEC(Gorilla),
    blast_radius      Float32                CODEC(Gorilla),
    state             Enum8('open'=1,'acknowledged'=2,'resolved'=3,'suppressed'=4,'correlated'=5),
    created_at        DateTime64(3)          CODEC(DoubleDelta, ZSTD(3)),
    resolved_at       Nullable(DateTime64(3)) CODEC(DoubleDelta, ZSTD(3)),
    root_cause        Nullable(String)       CODEC(ZSTD(9)),
    runbook_url       Nullable(String)       CODEC(ZSTD(3)),
    audit_tx_id       Nullable(String)       CODEC(ZSTD(3))
) ENGINE = ReplacingMergeTree(created_at)
ORDER BY (tenant_id, created_at, alert_id);

-- ---------------------------------------------------------------------------
-- Per-tenant query quotas
-- ---------------------------------------------------------------------------
CREATE SETTINGS PROFILE IF NOT EXISTS nexus_tenant_query_quota
SETTINGS
    max_execution_time = 30,
    max_memory_usage = 4294967296,
    max_rows_to_read = 1000000000,
    max_result_rows = 100000;
