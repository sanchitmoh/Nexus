# ClickHouse Writer Service

## 📋 Overview

The **ClickHouse Writer Service** is responsible for consuming raw telemetry events and alerts from Kafka topics and persisting them to ClickHouse, the columnar analytical database optimized for time-series queries. It handles traces, metrics, logs, and alerts with CODEC-optimized schema for storage efficiency and query performance.

## 🎯 Responsibilities

- **Kafka Consumption**: Consume from `raw.traces`, `raw.metrics`, `raw.logs`, and `alert.events` topics
- **Schema Validation**: Deserialize Protobuf messages with fallback to JSON
- **Batch Writing**: Batch inserts to ClickHouse for optimal throughput
- **Error Handling**: Publish decode/insert failures to DLQ topics
- **Data Transformation**: Convert domain events to ClickHouse table rows
- **Performance Optimization**: Use JDBC batch operations with configurable batching

## 🏗️ Architecture

```
┌─────────────────────────────────────┐
│ Kafka Topics                        │
│ - raw.traces                        │
│ - raw.metrics                       │
│ - raw.logs                          │
│ - alert.events                      │
└──────────────┬──────────────────────┘
               │
               ↓
┌──────────────────────────────────────┐
│  ClickHouse Writer Service           │
│  ┌────────────────────────────────┐  │
│  │ RawTelemetryConsumer           │  │
│  │ (@KafkaListener x3)            │  │
│  └─────────────┬──────────────────┘  │
│                │                      │
│  ┌────────────────────────────────┐  │
│  │ AlertConsumer                  │  │
│  │ (@KafkaListener)               │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ TelemetryDecoder               │  │
│  │ (Protobuf → Domain Objects)    │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ ClickHouse Writers             │  │
│  │ - TraceWriter (batch 500ms)    │  │
│  │ - MetricWriter (batch 500ms)   │  │
│  │ - LogWriter (batch 500ms)      │  │
│  │ - AlertWriter (batch 500ms)    │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ DLQ Publisher                  │  │
│  │ (on failures)                  │  │
│  └────────────────────────────────┘  │
└──────────┬──────────────┬────────────┘
           ↓              ↓
    ┌─────────────┐  ┌──────────┐
    │ ClickHouse  │  │ DLQ      │
    │ Tables      │  │ Topics   │
    └─────────────┘  └──────────┘
```

## 🔧 Technology Stack

- **Java 21** with Virtual Threads
- **Spring Boot 3.4.6** with Spring Kafka
- **ClickHouse JDBC 0.7.2**
- **Kafka 3.8** with Protobuf deserialization
- **Confluent Schema Registry** integration
- **Jackson** for JSON fallback parsing

## 📁 Project Structure

```
clickhouse-writer/
├── src/main/java/com/nexus/chwriter/
│   ├── ClickHouseWriterApplication.java      # Spring Boot entry point
│   ├── config/
│   │   └── KafkaConsumerConfig.java          # Kafka consumer beans
│   ├── kafka/
│   │   ├── RawTelemetryConsumer.java         # 3 @KafkaListener methods
│   │   ├── AlertConsumer.java                # Alert @KafkaListener
│   │   ├── TelemetryDecoder.java             # Protobuf/JSON decoder
│   │   ├── TelemetryDecodeException.java     # Custom exception
│   │   └── ChWriterDlqPublisher.java         # DLQ publisher
│   ├── model/
│   │   ├── AlertEventRecord.java             # Alert event DTO
│   │   ├── AlertSeverity.java                # Alert severity enum
│   │   └── AlertStatus.java                  # Alert status enum
│   └── sink/
│       ├── ClickHouseTraceWriter.java        # Span batch writer
│       ├── ClickHouseMetricWriter.java       # Metric batch writer
│       ├── ClickHouseLogWriter.java          # Log batch writer
│       └── ClickHouseAlertWriter.java        # Alert batch writer
├── src/main/resources/
│   └── application.yml
└── pom.xml
```

## ⚙️ Configuration

### application.yml

```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: clickhouse-writer
      auto-offset-reset: earliest
      max-poll-records: 500
      fetch-min-size: 1MB
      fetch-max-wait: 500ms
    properties:
      schema.registry.url: http://localhost:8081

nexus:
  clickhouse:
    url: jdbc:clickhouse://localhost:8123/nexus
    username: default
    password: ""
    batch-size: 10000
    batch-timeout-ms: 500
  
  kafka:
    topics:
      raw-traces: raw.traces
      raw-metrics: raw.metrics
      raw-logs: raw.logs
      dlq-traces: raw.traces.dlq
      dlq-metrics: raw.metrics.dlq
      dlq-logs: raw.logs.dlq
```

## 🗄️ ClickHouse Schema

### Traces Table (CODEC-Optimized)

```sql
CREATE TABLE IF NOT EXISTS nexus.traces (
    tenant_id String CODEC(ZSTD(9)),
    trace_id String CODEC(ZSTD(9)),
    span_id String CODEC(ZSTD(9)),
    parent_span_id String CODEC(ZSTD(9)),
    service_name LowCardinality(String),
    operation_name String CODEC(ZSTD(9)),
    start_time_nanos Int64 CODEC(DoubleDelta),
    duration_nanos Int64 CODEC(T64),
    status_code LowCardinality(String),
    status_message String CODEC(ZSTD(9)),
    attributes Map(String, String) CODEC(ZSTD(9)),
    resource_attributes Map(String, String) CODEC(ZSTD(9)),
    environment LowCardinality(String),
    sampling_decision LowCardinality(String),
    ingest_timestamp DateTime64(3) DEFAULT now64(3)
) ENGINE = MergeTree()
PARTITION BY toYYYYMMDD(toDateTime(start_time_nanos / 1000000000))
ORDER BY (tenant_id, service_name, start_time_nanos, trace_id)
TTL toDateTime(start_time_nanos / 1000000000) + INTERVAL 7 DAY;
```

**CODEC Optimizations:**
- `DoubleDelta` - For timestamps (highly compressible)
- `T64` - For durations (integer delta encoding)
- `ZSTD(9)` - High compression for strings/maps
- `LowCardinality` - For low-cardinality string fields

### Metrics Table

```sql
CREATE TABLE IF NOT EXISTS nexus.metrics (
    tenant_id String CODEC(ZSTD(9)),
    metric_name LowCardinality(String),
    metric_type LowCardinality(String),
    value Float64 CODEC(Gorilla),
    timestamp_nanos Int64 CODEC(DoubleDelta),
    service_name LowCardinality(String),
    environment LowCardinality(String),
    labels Map(String, String) CODEC(ZSTD(9)),
    ingest_timestamp DateTime64(3) DEFAULT now64(3)
) ENGINE = MergeTree()
PARTITION BY toYYYYMMDD(toDateTime(timestamp_nanos / 1000000000))
ORDER BY (tenant_id, metric_name, service_name, timestamp_nanos)
TTL toDateTime(timestamp_nanos / 1000000000) + INTERVAL 7 DAY;
```

**CODEC Optimizations:**
- `Gorilla` - For floating-point metric values (time-series optimized)

### Logs Table

```sql
CREATE TABLE IF NOT EXISTS nexus.logs (
    tenant_id String CODEC(ZSTD(9)),
    timestamp_nanos Int64 CODEC(DoubleDelta),
    severity LowCardinality(String),
    body String CODEC(ZSTD(9)),
    service_name LowCardinality(String),
    environment LowCardinality(String),
    trace_id String CODEC(ZSTD(9)),
    span_id String CODEC(ZSTD(9)),
    attributes Map(String, String) CODEC(ZSTD(9)),
    ingest_timestamp DateTime64(3) DEFAULT now64(3)
) ENGINE = MergeTree()
PARTITION BY toYYYYMMDD(toDateTime(timestamp_nanos / 1000000000))
ORDER BY (tenant_id, service_name, timestamp_nanos)
TTL toDateTime(timestamp_nanos / 1000000000) + INTERVAL 7 DAY;
```

## 🚀 Running the Service

### Standalone

```bash
cd nexus-platform/services/clickhouse-writer
mvn spring-boot:run
```

### With Docker

```bash
docker build -t nexus/clickhouse-writer:latest .
docker run nexus/clickhouse-writer:latest
```

## 🔑 Key Components

### 1. RawTelemetryConsumer

Kafka listeners for each signal type:

```java
@KafkaListener(topics = "${nexus.kafka.topics.raw-traces}", groupId = "clickhouse-writer")
public void consumeTraces(List<ConsumerRecord<byte[], byte[]>> records) {
    List<SpanTelemetryEvent> spans = records.stream()
        .map(record -> decoder.decode(record.topic(), record.value()))
        .filter(event -> event instanceof SpanTelemetryEvent)
        .map(event -> (SpanTelemetryEvent) event)
        .toList();
    
    if (!spans.isEmpty()) {
        traceWriter.write(spans);
    }
}
```

### 2. TelemetryDecoder

Deserializes Protobuf with JSON fallback:

```java
public TelemetryEvent decode(String topic, byte[] payload) {
    try {
        // Try Protobuf first
        return protoDeserializer.deserialize(topic, payload);
    } catch (SerializationException e) {
        // Fallback to JSON
        return decodeJson(payload, e);
    }
}
```

### 3. Batch Writers

Each writer batches inserts for optimal throughput:

```java
public void write(List<SpanTelemetryEvent> spans) {
    String sql = "INSERT INTO nexus.traces (...) VALUES (?, ?, ...)";
    
    jdbc.batchUpdate(sql, new BatchPreparedStatementSetter() {
        @Override
        public void setValues(PreparedStatement ps, int i) throws SQLException {
            SpanTelemetryEvent span = spans.get(i);
            ps.setString(1, span.tenantId());
            ps.setString(2, span.traceId());
            // ... set all fields
        }
        
        @Override
        public int getBatchSize() {
            return spans.size();
        }
    });
}
```

### 4. DLQ Publisher

Publishes failures to DLQ topics:

```java
public void publishDecodeFailure(String sourceTopic, int partition, 
                                 long offset, byte[] payload, String error) {
    DlqEnvelope envelope = DlqEnvelope.builder()
        .originalTopic(sourceTopic)
        .partition(partition)
        .offset(offset)
        .payload(payload)
        .errorCode("DECODE_FAILURE")
        .errorMessage(error)
        .timestamp(Instant.now())
        .build();
    
    String dlqTopic = dlqTopicFor(sourceTopic);
    dlqProducer.send(new ProducerRecord<>(dlqTopic, envelope));
}
```

## 📊 Metrics & Monitoring

Prometheus metrics:

- `chwriter_consumed_total` - Total records consumed by signal type
- `chwriter_decode_failures_total` - Decode failures by topic
- `chwriter_insert_failures_total` - ClickHouse insert failures
- `chwriter_batch_size` - Batch size histogram
- `chwriter_batch_duration_seconds` - Batch write latency
- `chwriter_dlq_published_total` - DLQ events published

## 🧪 Testing

### Unit Tests

```bash
mvn test
```

### Integration Tests

Uses Testcontainers for ClickHouse:

```bash
mvn verify
```

## ✅ Current Status

**Implementation Status**: ✅ **COMPLETED**

### Implemented Features
- [x] Kafka consumers for all 4 signal types (Traces, Metrics, Logs, Alerts)
- [x] Protobuf deserialization with Schema Registry
- [x] JSON deserialization for Alert events
- [x] JDBC batch writing to ClickHouse
- [x] DLQ publishing for failures
- [x] CODEC-optimized table schemas
- [x] Batch size and timeout configuration

### Alert Sink Implementation (NEW)
- [x] AlertConsumer for `alert.events` Kafka topic
- [x] ClickHouseAlertWriter with batch inserts
- [x] Alert model classes (AlertEventRecord, AlertSeverity, AlertStatus)
- [x] Severity mapping (INFO/WARNING/ERROR/CRITICAL → low/medium/high/critical)
- [x] Status mapping (OPEN/ACKNOWLEDGED/SUPPRESSED/RESOLVED)
- [x] Integration with nexus.alerts table
- [x] DLQ support for failed alert writes

## 🚨 Alert Sink Details

### Alert Event Flow

```
Alert Engine → alert.events (Kafka) → AlertConsumer → ClickHouseAlertWriter → nexus.alerts (ClickHouse)
```

### Alert Table Schema

```sql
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
```

### Severity Mapping

| AlertSeverity (Java) | ClickHouse Enum8 | Weight |
|----------------------|------------------|--------|
| CRITICAL | critical (1) | 4 |
| ERROR | high (2) | 3 |
| WARNING | medium (3) | 2 |
| INFO | low (4) | 1 |

### Status Mapping

| AlertStatus (Java) | ClickHouse Enum8 |
|--------------------|------------------|
| OPEN | open (1) |
| ACKNOWLEDGED | acknowledged (2) |
| RESOLVED | resolved (3) |
| SUPPRESSED | suppressed (4) |

### Configuration

```yaml
nexus:
  kafka:
    topics:
      alert-events: alert.events

spring:
  kafka:
    consumer:
      properties:
        spring.json.trusted.packages: com.nexus.chwriter.model,com.nexus.alert.service
```

### AlertConsumer Implementation

```java
@Component
public class AlertConsumer {
    @KafkaListener(
            topics = "${nexus.kafka.topics.alert-events:alert.events}",
            containerFactory = "alertBatchFactory")
    public void alerts(List<ConsumerRecord<String, AlertEventRecord>> records, Acknowledgment ack) {
        List<AlertEventRecord> batch = records.stream()
            .map(ConsumerRecord::value)
            .filter(Objects::nonNull)
            .toList();
        
        if (!batch.isEmpty()) {
            writeWithRowIsolation(batch, records.get(0).topic());
        }
        ack.acknowledge();
    }
}
```

### Known Limitations
- No retry logic for transient ClickHouse failures
- Single-threaded batch writing per signal type
- No circuit breaker for ClickHouse connection
- Alert events use JSON deserialization (not Protobuf)

## 🚧 Future Enhancements

- [ ] Retry with exponential backoff for ClickHouse failures
- [ ] Parallel batch writing with Virtual Threads
- [ ] Circuit breaker for database failures
- [ ] Dynamic batch sizing based on throughput
- [ ] ClickHouse connection pooling optimization
- [ ] Metrics for ClickHouse query performance
- [ ] Support for ClickHouse ReplicatedMergeTree

## 🐛 Troubleshooting & Operational Runbook

### Common Issues & Resolution

#### Issue 1: High Consumer Lag

**Symptoms:**
- Kafka consumer lag > 10,000 messages
- Metric: `kafka_consumer_records_lag_max{group="clickhouse-writer"}` increasing
- Dashboard shows delayed data ingestion

**Root Causes:**
- ClickHouse write throughput insufficient
- Batch size too small
- Network latency to ClickHouse
- ClickHouse merge operations blocking inserts

**Diagnostic Steps:**
```bash
# Check consumer lag
kafka-consumer-groups --bootstrap-server localhost:9092 \
  --group clickhouse-writer --describe

# Check ClickHouse insert rate
clickhouse-client --query "SELECT count() FROM system.query_log 
  WHERE type = 'QueryFinish' AND query_kind = 'Insert' 
  AND event_time > now() - INTERVAL 5 MINUTE"

# Check batch write duration
curl http://localhost:8091/actuator/metrics/chwriter_batch_duration_seconds
```

**Resolution:**
```bash
# 1. Increase batch size (application.yml)
nexus:
  clickhouse:
    batch-size: 20000  # from 10000
    batch-timeout-ms: 1000  # from 500

# 2. Optimize ClickHouse merges
clickhouse-client --query "OPTIMIZE TABLE nexus.traces FINAL"

# 3. Add more ClickHouse writer instances
kubectl scale deployment clickhouse-writer --replicas=3

# 4. Increase Kafka consumer threads
spring:
  kafka:
    consumer:
      concurrency: 3  # parallel consumers per topic
```

**Prevention:**
- Monitor `chwriter_batch_duration_seconds` - alert if p99 > 2s
- Set up auto-scaling based on consumer lag
- Tune ClickHouse `max_insert_threads` setting

---

#### Issue 2: Decode Failures (High DLQ Rate)

**Symptoms:**
- Metric: `chwriter_decode_failures_total` increasing rapidly
- DLQ topics (`raw.*.dlq`) accumulating messages
- Error logs: "Failed to deserialize Protobuf message"

**Root Causes:**
- Schema Registry unavailable
- Incompatible Protobuf schema version
- Corrupted Kafka messages
- Non-Protobuf messages on raw topics

**Diagnostic Steps:**
```bash
# Check Schema Registry connectivity
curl http://localhost:8081/subjects

# Check DLQ message count
kafka-run-class kafka.tools.GetOffsetShell \
  --broker-list localhost:9092 \
  --topic raw.traces.dlq

# Inspect DLQ messages
kafka-console-consumer --bootstrap-server localhost:9092 \
  --topic raw.traces.dlq --from-beginning --max-messages 10

# Check decode failure rate
curl http://localhost:8091/actuator/metrics/chwriter_decode_failures_total
```

**Resolution:**
```bash
# 1. Verify Schema Registry health
curl http://localhost:8081/subjects/SpanTelemetry-value/versions/latest

# 2. Check schema compatibility mode
curl http://localhost:8081/config | jq '.compatibilityLevel'
# Should be: BACKWARD or BACKWARD_TRANSITIVE

# 3. Re-process DLQ messages after fix
./tools/dlq-inspector/reprocess-dlq.sh raw.traces.dlq

# 4. If schema incompatible, rollback producer or update schema
```

**Prevention:**
- Enable schema validation in Schema Registry
- Set compatibility mode to `BACKWARD_TRANSITIVE`
- Add integration tests for schema evolution
- Monitor `chwriter_decode_failures_total` - alert if rate > 1%

---

#### Issue 3: ClickHouse Connection Pool Exhausted

**Symptoms:**
- Error logs: "Could not get JDBC Connection"
- Metric: `hikaricp_connections_active` at maximum
- API timeouts: 5xx errors from query-api

**Root Causes:**
- Too many concurrent batch writes
- Long-running ClickHouse queries blocking pool
- Connection leak in application code
- ClickHouse server overloaded

**Diagnostic Steps:**
```bash
# Check connection pool metrics
curl http://localhost:8091/actuator/metrics/hikaricp_connections_active
curl http://localhost:8091/actuator/metrics/hikaricp_connections_pending

# Check ClickHouse active connections
clickhouse-client --query "SELECT count() FROM system.processes"

# Check for long-running queries
clickhouse-client --query "SELECT query_id, query, elapsed 
  FROM system.processes WHERE elapsed > 30 ORDER BY elapsed DESC"

# Check connection pool config
curl http://localhost:8091/actuator/configprops | jq '.spring.datasource.hikari'
```

**Resolution:**
```bash
# 1. Increase connection pool size (application.yml)
spring:
  datasource:
    hikari:
      maximum-pool-size: 20  # from 10
      minimum-idle: 5
      connection-timeout: 30000

# 2. Kill long-running ClickHouse queries
clickhouse-client --query "KILL QUERY WHERE query_id = '<query-id>'"

# 3. Restart service if connection leak suspected
kubectl rollout restart deployment/clickhouse-writer

# 4. Add circuit breaker (application.yml)
resilience4j:
  circuitbreaker:
    instances:
      clickhouse:
        failure-rate-threshold: 50
        wait-duration-in-open-state: 30s
```

**Prevention:**
- Monitor `hikaricp_connections_active` - alert if > 80% of max
- Set connection timeout to prevent indefinite blocking
- Implement circuit breaker for ClickHouse failures
- Use connection pool leak detection: `leak-detection-threshold: 60000`

---

#### Issue 4: ClickHouse Disk Space Full

**Symptoms:**
- Error logs: "No space left on device"
- ClickHouse inserts failing with ENOSPC
- Metric: `clickhouse_disk_usage_percent` > 90%

**Root Causes:**
- TTL not deleting old data
- MergeTree parts not being merged
- Excessive data retention
- Disk quota reached

**Diagnostic Steps:**
```bash
# Check disk usage
clickhouse-client --query "SELECT name, path, free_space, total_space 
  FROM system.disks"

# Check table sizes
clickhouse-client --query "SELECT table, sum(bytes) AS size 
  FROM system.parts WHERE active GROUP BY table ORDER BY size DESC"

# Check TTL expiration
clickhouse-client --query "SELECT table, delete_ttl_info_min, delete_ttl_info_max 
  FROM system.tables WHERE database = 'nexus'"

# Check pending merges
clickhouse-client --query "SELECT count() FROM system.merges"
```

**Resolution:**
```bash
# 1. Force TTL deletion
clickhouse-client --query "OPTIMIZE TABLE nexus.traces FINAL"
clickhouse-client --query "OPTIMIZE TABLE nexus.metrics FINAL"
clickhouse-client --query "OPTIMIZE TABLE nexus.logs FINAL"

# 2. Drop old partitions manually
clickhouse-client --query "ALTER TABLE nexus.traces DROP PARTITION '20260101'"

# 3. Reduce TTL period if needed
clickhouse-client --query "ALTER TABLE nexus.traces MODIFY TTL 
  toDateTime(start_time_nanos / 1000000000) + INTERVAL 3 DAY"

# 4. Add more disk space (Kubernetes)
kubectl edit pvc clickhouse-data -n nexus
# Increase storage request
```

**Prevention:**
- Monitor `clickhouse_disk_usage_percent` - alert if > 75%
- Set up automated TTL enforcement with cron job
- Implement data retention policies per tenant
- Use remote storage (S3) for old data archival

---

#### Issue 5: Memory Pressure / OOM

**Symptoms:**
- Service crashes with `OutOfMemoryError`
- Metric: `jvm_memory_used_bytes` near `jvm_memory_max_bytes`
- Kubernetes pod restarts frequently

**Root Causes:**
- Large batch sizes consuming heap
- Memory leak in batch processing
- Insufficient heap allocation
- ClickHouse JDBC driver buffering

**Diagnostic Steps:**
```bash
# Check JVM memory usage
curl http://localhost:8091/actuator/metrics/jvm_memory_used_bytes
curl http://localhost:8091/actuator/metrics/jvm_memory_max_bytes

# Check heap dump before crash
kubectl exec -it clickhouse-writer-pod -- jmap -dump:format=b,file=/tmp/heap.bin <pid>

# Analyze GC activity
curl http://localhost:8091/actuator/metrics/jvm_gc_pause | jq .
```

**Resolution:**
```bash
# 1. Increase heap size (Kubernetes deployment)
env:
  - name: JAVA_OPTS
    value: "-Xmx4g -Xms2g"  # from -Xmx2g

# 2. Reduce batch size
nexus:
  clickhouse:
    batch-size: 5000  # from 10000

# 3. Enable G1GC for better pause times
JAVA_OPTS="-XX:+UseG1GC -XX:MaxGCPauseMillis=200"

# 4. Add memory request/limit in k8s
resources:
  requests:
    memory: "2Gi"
  limits:
    memory: "4Gi"
```

**Prevention:**
- Monitor `jvm_memory_used_bytes` - alert if > 85% of max
- Set up memory leak detection with profiling
- Use `-XX:+HeapDumpOnOutOfMemoryError` for post-mortem analysis
- Tune batch sizes based on available heap

---

### Emergency Procedures

#### Complete Service Outage

```bash
# 1. Check service status
kubectl get pods -l app=clickhouse-writer

# 2. Check recent logs
kubectl logs -l app=clickhouse-writer --tail=100

# 3. Check dependencies
curl http://localhost:9092  # Kafka
curl http://localhost:8123/ping  # ClickHouse

# 4. Restart service
kubectl rollout restart deployment/clickhouse-writer

# 5. Verify recovery
kubectl logs -f deployment/clickhouse-writer
```

#### Data Loss Investigation

```bash
# 1. Check Kafka offsets
kafka-consumer-groups --bootstrap-server localhost:9092 \
  --group clickhouse-writer --describe

# 2. Check ClickHouse data count
clickhouse-client --query "SELECT count() FROM nexus.traces 
  WHERE ingest_timestamp > now() - INTERVAL 1 HOUR"

# 3. Compare with Kafka message count
kafka-run-class kafka.tools.GetOffsetShell \
  --broker-list localhost:9092 --topic raw.traces --time -1

# 4. Check DLQ for dropped messages
kafka-console-consumer --bootstrap-server localhost:9092 \
  --topic raw.traces.dlq --from-beginning | wc -l
```

---

### Health Checks

```bash
# Service health
curl http://localhost:8091/actuator/health

# Kafka connectivity
curl http://localhost:8091/actuator/health/kafka

# ClickHouse connectivity  
curl http://localhost:8091/actuator/health/db

# Metrics endpoint
curl http://localhost:8091/actuator/prometheus
```

---

### Performance Tuning

**Optimal Configuration for High Throughput:**

```yaml
nexus:
  clickhouse:
    batch-size: 20000
    batch-timeout-ms: 1000

spring:
  kafka:
    consumer:
      max-poll-records: 1000
      fetch-min-size: 1048576  # 1MB
      concurrency: 3
    properties:
      max.partition.fetch.bytes: 5242880  # 5MB

  datasource:
    hikari:
      maximum-pool-size: 20
      minimum-idle: 10
```

**JVM Settings:**
```bash
JAVA_OPTS="-Xmx4g -Xms2g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 
  -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/tmp"
```

## 📚 Related Documentation

- [ClickHouse DDL Scripts](../../scripts/clickhouse-init/)
- [Shared Models](../../shared/shared-models/)
- [DLQ Inspector Tool](../../tools/dlq-inspector/)

## 🤝 Dependencies

### Upstream
- **Apache Kafka** - Raw telemetry topics
- **Confluent Schema Registry** - Protobuf schemas

### Downstream
- **ClickHouse** - Time-series data store

---

**Service Port**: 8091 (HTTP)  
**Health Check**: `/actuator/health`  
**Metrics**: `/actuator/prometheus`
