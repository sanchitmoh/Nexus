CREATE TABLE IF NOT EXISTS nexus.metrics
(
    tenant_id         LowCardinality(String)  CODEC(ZSTD(3)),
    metric_name       LowCardinality(String)  CODEC(ZSTD(3)),
    timestamp         DateTime64(3)           CODEC(DoubleDelta, ZSTD(3)),
    value             Float64                 CODEC(Gorilla, ZSTD(3)),
    metric_type       Enum8('gauge' = 1, 'counter' = 2, 'histogram' = 3, 'summary' = 4),
    labels            Map(String, String)     CODEC(ZSTD(9)),
    exemplar_trace_id Nullable(String)        CODEC(ZSTD(3))
)
ENGINE = MergeTree()
PARTITION BY (tenant_id, toYYYYMM(timestamp))
ORDER BY (tenant_id, metric_name, timestamp)
TTL toDateTime(timestamp) + INTERVAL 90 DAY
SETTINGS index_granularity = 8192;
