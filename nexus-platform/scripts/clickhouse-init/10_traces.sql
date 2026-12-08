CREATE TABLE IF NOT EXISTS nexus.traces
(
    tenant_id         LowCardinality(String)  CODEC(ZSTD(3)),
    trace_id          String                  CODEC(ZSTD(3)),
    span_id           String                  CODEC(ZSTD(3)),
    parent_span_id    Nullable(String)        CODEC(ZSTD(3)),
    service_name      LowCardinality(String)  CODEC(ZSTD(3)),
    operation_name    String                  CODEC(ZSTD(3)),
    start_time        DateTime64(9)           CODEC(DoubleDelta, ZSTD(3)),
    duration_ns       UInt64                  CODEC(T64, ZSTD(3)),
    status_code       UInt8                   CODEC(T64, ZSTD(3)),
    error             UInt8                   CODEC(T64, ZSTD(3)),
    sampling_decision LowCardinality(String)  CODEC(ZSTD(3)),
    attributes        Map(String, String)     CODEC(ZSTD(9)),
    resource_attrs    Map(String, String)     CODEC(ZSTD(9)),
    INDEX idx_service service_name TYPE bloom_filter GRANULARITY 1,
    INDEX idx_error error TYPE minmax GRANULARITY 1
)
ENGINE = MergeTree()
PARTITION BY (tenant_id, toYYYYMMDD(start_time))
ORDER BY (tenant_id, service_name, start_time)
TTL start_time + INTERVAL 7 DAY
SETTINGS index_granularity = 8192;
