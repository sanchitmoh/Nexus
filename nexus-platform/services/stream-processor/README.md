# Stream Processor Service

## 📋 Overview

The **Stream Processor** is the real-time analytics engine of NexusObserver, built on Apache Flink. It runs multiple parallel jobs that perform windowed aggregations, anomaly detection using Z-score analysis, and log pattern matching using Aho-Corasick tries. All jobs use bounded out-of-orderness watermarks for handling late-arriving data.

## 🎯 Responsibilities

- **Metric Aggregation**: Sliding window aggregations (1m, 5m, 1h) with tumbling windows for SLO
- **Anomaly Detection**: Z-score calculation against rolling baselines with 3σ threshold
- **Log Pattern Matching**: Aho-Corasick trie-based pattern detection in log messages
- **Watermark Management**: Bounded out-of-orderness (2 seconds) for handling late data
- **State Management**: RocksDB incremental checkpointing to S3
- **DLQ Side Outputs**: Route malformed/late data to separate Kafka topics
- **Late Data Handling**: Tag and route late arrivals without dropping

## 🏗️ Architecture

```
┌─────────────────────────────────────────────────────┐
│ Kafka Source Topics                                 │
│ - raw.traces, raw.metrics, raw.logs                │
└────────────────┬────────────────────────────────────┘
                 │
                 ↓
┌─────────────────────────────────────────────────────┐
│ Watermark Strategy (BoundedOutOfOrderness 2s)      │
│ + Idleness Detection (1 minute)                    │
└────────────────┬────────────────────────────────────┘
                 │
    ┌────────────┼────────────┐
    ↓            ↓            ↓
┌─────────┐ ┌─────────┐ ┌──────────┐
│ Job A:  │ │ Job B:  │ │ Job C:   │
│ Metric  │ │ Anomaly │ │ Log      │
│ Agg     │ │ Score   │ │ Pattern  │
└────┬────┘ └────┬────┘ └────┬─────┘
     │           │           │
     ↓           ↓           ↓
┌─────────────────────────────────────────────────────┐
│ Side Outputs (DLQ)                                  │
│ - Malformed events                                  │
│ - Late arrivals (>2s)                               │
│ - Validation failures                               │
└────────────────┬────────────────────────────────────┘
                 ↓
┌─────────────────────────────────────────────────────┐
│ Kafka Sink Topics                                   │
│ - aggregated.metrics                                │
│ - anomaly.scored.events                             │
│ - log.pattern.matches                               │
│ - raw.*.late (late data)                            │
│ - raw.*.dlq (malformed)                             │
└─────────────────────────────────────────────────────┘
```

## 🔧 Technology Stack

- **Apache Flink 1.19** with DataStream API
- **Java 21** for Flink job implementation
- **RocksDB** incremental state backend
- **Kafka 3.8** source and sink connectors
- **S3** for checkpoint storage (planned)
- **Protobuf** for message serialization

## 📁 Project Structure

```
stream-processor/
├── src/main/java/com/nexus/stream/
│   ├── StreamProcessorApplication.java       # Flink job entry points
│   ├── config/
│   │   ├── StreamProcessorConfig.java        # Environment-based config
│   │   └── StreamWatermarks.java             # Watermark strategies
│   ├── anomaly/
│   │   ├── AnomalyScoringJob.java            # Job B: Anomaly detection
│   │   ├── AnomalyScoringFunction.java       # Z-score calculation
│   │   ├── SpanValidationFunction.java       # Span validation
│   │   ├── AnomalyThresholds.java            # Per-metric thresholds
│   │   ├── RollingBaseline.java              # Welford's algorithm
│   │   ├── ZScoreCalculator.java             # Z-score helper
│   │   └── SpanAnomalyKey.java               # Keying strategy
│   ├── aggregation/
│   │   ├── MetricAggregationJob.java         # Job A: Windowed aggregation
│   │   └── AggregationFunction.java          # Window aggregation logic
│   ├── pattern/
│   │   ├── LogPatternJob.java                # Job C: Pattern matching
│   │   └── AhoCorasickMatcher.java           # Pattern matching engine
│   ├── kafka/
│   │   └── JsonSerializationSchema.java      # Kafka sink serialization
│   └── model/
│       ├── RawTelemetryRecord.java           # Input record wrapper
│       └── AnomalyScoredEvent.java           # Anomaly output
├── src/main/resources/
│   └── flink-conf.yaml                        # Flink configuration
└── pom.xml
```

## ⚙️ Configuration

### flink-conf.yaml

```yaml
# State Backend Configuration
state.backend: rocksdb
state.backend.rocksdb.memory.managed: true
state.backend.incremental: true
state.checkpoints.dir: s3://nexus-flink-checkpoints/
state.savepoints.dir: s3://nexus-flink-savepoints/

# Checkpointing
execution.checkpointing.interval: 60000        # 60 seconds
execution.checkpointing.timeout: 120000         # 120s timeout
execution.checkpointing.max-concurrent-checkpoints: 1
execution.checkpointing.min-pause: 30000
execution.checkpointing.mode: EXACTLY_ONCE

# Restart Strategy
restart-strategy: fixed-delay
restart-strategy.fixed-delay.attempts: 3
restart-strategy.fixed-delay.delay: 30s

# Parallelism
parallelism.default: 8
taskmanager.numberOfTaskSlots: 4

# Memory
taskmanager.memory.process.size: 4096m
taskmanager.memory.managed.fraction: 0.4
```

### Environment Variables

```bash
KAFKA_BOOTSTRAP_SERVERS=localhost:9092
SCHEMA_REGISTRY_URL=http://localhost:8081
WATERMARK_MAX_OUT_OF_ORDERNESS_MS=2000
WATERMARK_IDLE_TIMEOUT_MS=60000
ANOMALY_DEFAULT_SIGMA=3.0
CHECKPOINT_INTERVAL_MS=60000
```

## 🔑 Key Components

### 1. Watermark Strategy

Bounded out-of-orderness with idleness detection:

```java
public static WatermarkStrategy<SpanTelemetryEvent> spans(StreamProcessorConfig config) {
    return WatermarkStrategy
        .<SpanTelemetryEvent>forBoundedOutOfOrderness(
            Duration.ofMillis(config.watermarkMaxOutOfOrdernessMs())
        )
        .withTimestampAssigner((event, timestamp) -> 
            event.timestampNanos() / 1_000_000  // Convert to milliseconds
        )
        .withIdleness(Duration.ofMillis(config.watermarkIdleTimeoutMs()));
}
```

**Why 2 seconds?**
- Mobile SDKs and network jitter cause out-of-order delivery
- 2s balances completeness vs latency
- Late arrivals >2s go to side output, not dropped

### 2. Job A: Metric Aggregation

Sliding windows with multiple time granularities:

```java
public static void build(DataStream<MetricTelemetryEvent> metrics, 
                        StreamProcessorConfig config) {
    DataStream<AggregatedMetric> aggregated = metrics
        .keyBy(event -> new MetricAggregationKey(
            event.tenantId(), 
            event.serviceName(), 
            event.metricName()
        ))
        .window(SlidingEventTimeWindows.of(
            Time.minutes(5), 
            Time.minutes(1)
        ))
        .aggregate(new MetricAggregationFunction())
        .name("metric-aggregation");
    
    // Sink to Kafka
    aggregated.sinkTo(KafkaSink.builder()
        .setBootstrapServers(config.kafkaBootstrapServers())
        .setRecordSerializer(new JsonSerializationSchema<>("aggregated.metrics"))
        .build()
    );
}
```

### 3. Job B: Anomaly Detection

Z-score calculation with rolling baseline:

```java
@Override
public void processElement(RawTelemetryRecord record, 
                          Context ctx, 
                          Collector<AnomalyScoredEvent> out) throws Exception {
    SpanTelemetryEvent span = (SpanTelemetryEvent) record.event();
    
    // Get or create baseline for this metric
    RollingBaseline baseline = getRuntimeContext()
        .getState(baselineState)
        .value();
    
    if (baseline == null) {
        baseline = RollingBaseline.empty();
    }
    
    // Calculate Z-score for duration
    double durationMs = span.durationNanos() / 1_000_000.0;
    double zScore = ZScoreCalculator.zScore(durationMs, baseline);
    
    // Update baseline
    baseline = baseline.add(durationMs);
    getRuntimeContext().getState(baselineState).update(baseline);
    
    // Emit anomaly if threshold exceeded
    if (thresholds.anomalous("span.duration", zScore)) {
        AnomalyScoredEvent anomaly = AnomalyScoredEvent.builder()
            .event(span)
            .metricName("span.duration")
            .zScore(zScore)
            .threshold(thresholds.threshold("span.duration"))
            .reason(reason("span.duration", zScore, thresholds.threshold("span.duration")))
            .detectedAt(Instant.now())
            .build();
        
        out.collect(anomaly);
    }
}
```

**Z-Score Calculation (Welford's Algorithm):**
- Maintains running mean and variance
- O(1) space complexity
- Numerically stable
- Perfect for streaming scenarios

### 4. Job C: Log Pattern Matching

Aho-Corasick trie for multi-pattern matching:

```java
public void processElement(LogTelemetryEvent log, 
                          Context ctx, 
                          Collector<PatternMatch> out) {
    // Load patterns from Redis (hot-reloadable)
    List<Pattern> patterns = patternLibrary.getPatterns(log.tenantId());
    
    // Build Aho-Corasick automaton
    AhoCorasickMatcher matcher = new AhoCorasickMatcher(patterns);
    
    // Find all pattern matches in log body
    List<Match> matches = matcher.findAll(log.body());
    
    for (Match match : matches) {
        PatternMatch event = PatternMatch.builder()
            .log(log)
            .patternId(match.patternId())
            .patternName(match.patternName())
            .matchOffset(match.offset())
            .matchLength(match.length())
            .build();
        
        out.collect(event);
    }
}
```

### 5. DLQ Side Outputs

Route failures without losing data:

```java
// Define side output tags
OutputTag<DlqEnvelope> DLQ_TAG = new OutputTag<>("dlq-malformed") {};
OutputTag<TelemetryEvent> LATE_TAG = new OutputTag<>("late-data") {};

// Validation function with side outputs
public void processElement(RawTelemetryRecord record, 
                          Context ctx, 
                          Collector<TelemetryEvent> out) {
    try {
        TelemetryEvent event = validate(record);
        out.collect(event);
    } catch (ValidationException e) {
        // Send to DLQ
        ctx.output(DLQ_TAG, dlq(record, "VALIDATION_FAILURE", e.getMessage()));
    }
}

// Extract side outputs
DataStream<DlqEnvelope> dlqStream = mainStream.getSideOutput(DLQ_TAG);
DataStream<TelemetryEvent> lateStream = mainStream.getSideOutput(LATE_TAG);

// Sink to separate Kafka topics
dlqStream.sinkTo(kafkaDlqSink);
lateStream.sinkTo(kafkaLateSink);
```

## 🚀 Running the Service

### Local Development

```bash
# Start Flink cluster
cd nexus-platform/flink
./bin/start-cluster.sh

# Submit Job A (Metric Aggregation)
./bin/flink run \
  --class com.nexus.stream.metrics.MetricAggregationJob \
  ../services/stream-processor/target/stream-processor-0.1.0-SNAPSHOT.jar

# Submit Job B (Anomaly Detection)
./bin/flink run \
  --class com.nexus.stream.anomaly.AnomalyScoringJob \
  ../services/stream-processor/target/stream-processor-0.1.0-SNAPSHOT.jar

# Submit Job C (Log Pattern Matching)
./bin/flink run \
  --class com.nexus.stream.logs.LogPatternMatchingJob \
  ../services/stream-processor/target/stream-processor-0.1.0-SNAPSHOT.jar
```

### Production Deployment (Zero-Downtime with Savepoint)

Use the savepoint deployment protocol for zero-downtime deployments:

```bash
# Deploy/upgrade Job A with state preservation
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.metrics.MetricAggregationJob \
  services/stream-processor/target/stream-processor.jar

# Deploy/upgrade Job B
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.anomaly.AnomalyScoringJob \
  services/stream-processor/target/stream-processor.jar

# Deploy/upgrade Job C
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.logs.LogPatternMatchingJob \
  services/stream-processor/target/stream-processor.jar
```

**See [`docs/flink-savepoint-protocol.md`](../../docs/flink-savepoint-protocol.md) for complete deployment guide.**

### Kubernetes Deployment

```bash
# Deploy Flink JobManager & TaskManager
kubectl apply -f k8s/flink-cluster.yaml

# Use savepoint deployment script with K8s port-forward
kubectl port-forward svc/flink-jobmanager 8081:8081
export FLINK_HOST=localhost
export FLINK_PORT=8081

./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.metrics.MetricAggregationJob \
  services/stream-processor/target/stream-processor.jar
```

## 📊 Metrics & Monitoring

Flink metrics exposed via Prometheus:

- `flink_taskmanager_job_task_operator_watermark` - Current watermark
- `flink_taskmanager_job_task_numRecordsIn` - Input throughput
- `flink_taskmanager_job_task_numRecordsOut` - Output throughput
- `flink_taskmanager_job_task_numLateRecordsDropped` - Late records
- `flink_jobmanager_job_lastCheckpointDuration` - Checkpoint duration
- `anomaly_detected_total` - Custom: Anomalies detected
- `pattern_matches_total` - Custom: Pattern matches found

## 🧪 Testing

### Unit Tests

```bash
mvn test
```

### Integration Tests (Flink MiniCluster)

```bash
mvn verify
```

## ✅ Current Status

**Implementation Status**: ✅ **COMPLETE (Phase 2)**

### Implemented Features
- [x] Watermark strategy (BoundedOutOfOrderness 2s)
- [x] Job A: Metric aggregation (sliding windows 1m/5m/1h + SLO tumbling 1m)
- [x] Job B: Anomaly detection with Z-score (Welford's rolling baseline)
- [x] Job C: Aho-Corasick log pattern matching (Redis-backed pattern library)
- [x] DLQ side outputs for validation failures (all three jobs)
- [x] Late data side outputs (>2s out of order) for metrics, traces, logs
- [x] S3 checkpointing integration (RocksDB incremental)
- [x] Configuration from environment variables
- [x] Exactly-once Kafka sinks with transactional guarantees
- [x] CI savepoint deployment protocol (zero-downtime deployments)
- [x] Watermark monitoring and idle partition detection

### Phase 6 Chaos Testing Ready
- [x] Stateful recovery validation via savepoint protocol
- [x] JobManager failover testing (checkpoint recovery)
- [x] S3 outage resilience testing
- [x] Late data handling verification

### Deployment
See [`docs/flink-savepoint-protocol.md`](../../docs/flink-savepoint-protocol.md) for:
- Zero-downtime deployment scripts (Bash + PowerShell)
- CI/CD integration examples (GitHub Actions)
- State compatibility and migration strategies
- Monitoring and troubleshooting guides

## 🚧 Future Enhancements

- [ ] State TTL for expired baselines (automatic cleanup)
- [ ] Dynamic threshold adjustment (ML-based anomaly thresholds)
- [ ] Flink SQL for ad-hoc queries (interactive analysis)
- [ ] Backfill jobs for historical data (batch processing)
- [ ] Multi-tenant isolation (separate state per tenant)
- [ ] Custom metrics and dashboards (Grafana integration)

## 🐛 Troubleshooting

### High Checkpoint Duration
- Reduce state size with TTL
- Increase `taskmanager.memory.managed.fraction`
- Use asynchronous snapshots

### Watermark Not Progressing
- Check for idle partitions
- Verify `withIdleness()` configuration
- Review `numLateRecordsDropped` metric

### Out of Memory Errors
- Increase RocksDB managed memory
- Reduce window size
- Enable spillable state backend

### Job Failures on Restart
- Check savepoint compatibility
- Verify state schema evolution
- Review restart strategy configuration

## 📚 Related Documentation

- [Watermark Strategy](../../docs/watermark-strategy.md) - Design decisions
- [Savepoint Protocol](../../docs/savepoint-protocol.md) - Deployment strategy
- [Flink Configuration](../../flink/flink-conf.yaml) - Cluster settings

## 🤝 Dependencies

### Upstream
- **Apache Kafka** - Raw telemetry topics

### Downstream
- **Apache Kafka** - Aggregated metrics, anomaly events
- **Alert Engine** - Consumes anomaly events
- **DLQ Topics** - Malformed/late data

---

**Flink UI**: http://localhost:8081  
**Parallelism**: 8 (default)  
**Checkpointing**: 60s interval
