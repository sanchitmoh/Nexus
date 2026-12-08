# Flink Watermark Strategy

## Decision

All Phase 2 Flink jobs use bounded out-of-orderness watermarks with a 2-second tolerance and 1-minute idle partition detection:

```java
WatermarkStrategy
    .<TelemetryEvent>forBoundedOutOfOrderness(Duration.ofSeconds(2))
    .withTimestampAssigner((event, timestamp) -> event.getTimestampNanos() / 1_000_000)
    .withIdleness(Duration.ofMinutes(1));
```

## Rationale

- Mobile SDKs and collector batching can reorder telemetry by small amounts.
- Two seconds preserves the common jitter window without pushing alert latency outside the sub-100ms processing goal once records are in Kafka.
- Idle partitions prevent low-traffic tenants from stalling event-time progress for active partitions.
- Late records are never silently dropped; metrics route to `raw.metrics.late`, and malformed records route to signal-specific DLQs.

## Job Usage

- `MetricAggregationJob` assigns event time from metric sample time and emits late metrics to `raw.metrics.late`.
- `AnomalyScoringJob` assigns event time from span start time and sends corrupt spans to `raw.traces.dlq`.
- `LogPatternMatchingJob` assigns event time from log time and sends unparseable logs to `raw.logs.dlq`.

## Recovery

Checkpointing is configured as exactly-once, incremental RocksDB state with S3-compatible checkpoint and savepoint storage. Local development uses MinIO through `flink/flink-conf.yaml`.
