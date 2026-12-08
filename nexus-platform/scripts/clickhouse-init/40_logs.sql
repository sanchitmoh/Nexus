CREATE TABLE IF NOT EXISTS nexus.logs
(
    tenant_id       LowCardinality(String)  CODEC(ZSTD(3)),
    service_name    LowCardinality(String)  CODEC(ZSTD(3)),
    timestamp       DateTime64(9)           CODEC(DoubleDelta, ZSTD(3)),
    severity        LowCardinality(String)  CODEC(ZSTD(3)),
    body            String                  CODEC(ZSTD(9)),
    trace_id        Nullable(String)        CODEC(ZSTD(3)),
    span_id         Nullable(String)        CODEC(ZSTD(3)),
    attributes      Map(String, String)     CODEC(ZSTD(9)),
    resource_attrs  Map(String, String)     CODEC(ZSTD(9)),
    INDEX idx_service service_name TYPE bloom_filter GRANULARITY 1
)
ENGINE = MergeTree()
PARTITION BY (tenant_id, toYYYYMMDD(timestamp))
ORDER BY (tenant_id, service_name, timestamp)
TTL timestamp + INTERVAL 30 DAY
SETTINGS index_granularity = 8192;
