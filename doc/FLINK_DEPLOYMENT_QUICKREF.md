# Flink Deployment Quick Reference

## 🚀 Zero-Downtime Deployment (Recommended)

### Deploy All Jobs

```bash
# Job A: Metric Aggregation
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.metrics.MetricAggregationJob \
  services/stream-processor/target/stream-processor.jar

# Job B: Anomaly Scoring
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.anomaly.AnomalyScoringJob \
  services/stream-processor/target/stream-processor.jar

# Job C: Log Pattern Matching
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.logs.LogPatternMatchingJob \
  services/stream-processor/target/stream-processor.jar
```

### PowerShell (Windows)

```powershell
# Job A
.\scripts\flink-deploy-with-savepoint.ps1 `
  -JobClass com.nexus.stream.metrics.MetricAggregationJob `
  -JarPath services\stream-processor\target\stream-processor.jar

# Job B
.\scripts\flink-deploy-with-savepoint.ps1 `
  -JobClass com.nexus.stream.anomaly.AnomalyScoringJob `
  -JarPath services\stream-processor\target\stream-processor.jar

# Job C
.\scripts\flink-deploy-with-savepoint.ps1 `
  -JobClass com.nexus.stream.logs.LogPatternMatchingJob `
  -JarPath services\stream-processor\target\stream-processor.jar
```

## 📊 Monitoring

### Flink Web UI

```
http://localhost:8081
```

**Key Metrics:**
- Job status: Running / Failed / Canceled
- Checkpoint duration and size
- Records in/out per second
- Watermark lag
- Late records dropped

### Prometheus Metrics

```bash
curl http://localhost:9249/metrics
```

**Critical Metrics:**
- `flink_jobmanager_job_lastCheckpointDuration` - Checkpoint time
- `flink_taskmanager_job_task_numLateRecordsDropped` - Late data count
- `flink_taskmanager_job_task_operator_watermark` - Current watermark

## 🔍 Troubleshooting

### Check Job Status

```bash
# List all jobs
curl http://localhost:8081/jobs

# Get job details
curl http://localhost:8081/jobs/{job-id}

# View TaskManager logs
curl http://localhost:8081/taskmanagers/{tm-id}/logs
```

### Trigger Manual Savepoint

```bash
# Create savepoint
curl -X POST http://localhost:8081/jobs/{job-id}/savepoints \
  -H "Content-Type: application/json" \
  -d '{"cancel-job": false}'

# Check savepoint status
curl http://localhost:8081/jobs/{job-id}/savepoints/{request-id}
```

### Cancel Job

```bash
# Cancel without savepoint
curl -X PATCH http://localhost:8081/jobs/{job-id}?mode=cancel

# Cancel with savepoint
curl -X POST http://localhost:8081/jobs/{job-id}/savepoints \
  -H "Content-Type: application/json" \
  -d '{"cancel-job": true}'
```

## 🛠️ Configuration

### Environment Variables

```bash
# Kafka
KAFKA_BOOTSTRAP_SERVERS=localhost:9092
SCHEMA_REGISTRY_URL=http://localhost:8081

# Topics
NEXUS_TOPIC_RAW_TRACES=raw.traces
NEXUS_TOPIC_RAW_METRICS=raw.metrics
NEXUS_TOPIC_RAW_LOGS=raw.logs
NEXUS_TOPIC_RAW_METRICS_LATE=raw.metrics.late
NEXUS_TOPIC_RAW_TRACES_LATE=raw.traces.late
NEXUS_TOPIC_RAW_LOGS_LATE=raw.logs.late
NEXUS_TOPIC_METRICS_AGGREGATED=metrics.aggregated
NEXUS_TOPIC_ANOMALY_SCORED=anomaly.scored
NEXUS_TOPIC_ALERT_EVENTS=alert.events

# Redis (Pattern Library)
REDIS_HOST=localhost
REDIS_PORT=6379
NEXUS_LOG_PATTERN_REDIS_KEY=nexus:log-patterns

# Watermarks
NEXUS_WATERMARK_OUT_OF_ORDERNESS=PT2S  # 2 seconds
NEXUS_IDLE_PARTITION_TIMEOUT=PT1M      # 1 minute

# Checkpointing
NEXUS_CHECKPOINT_INTERVAL=PT60S        # 60 seconds
NEXUS_CHECKPOINT_TIMEOUT=PT120S        # 120 seconds
NEXUS_FLINK_CHECKPOINTS_URI=s3://nexus-flink-checkpoints/
NEXUS_FLINK_SAVEPOINTS_URI=s3://nexus-flink-savepoints/
```

### Flink Configuration

See `flink/flink-conf.yaml`:

```yaml
# State backend
state.backend: rocksdb
state.backend.incremental: true
state.checkpoints.dir: s3://nexus-flink-checkpoints/
state.savepoints.dir: s3://nexus-flink-savepoints/

# S3 (MinIO local, S3 prod)
s3.endpoint: http://minio:9000
s3.path.style.access: true
s3.access-key: nexus
s3.secret-key: nexus_dev_secret

# Checkpointing
execution.checkpointing.interval: 60000
execution.checkpointing.mode: EXACTLY_ONCE
```

## 🧪 Testing

### Integration Tests

```bash
cd services/stream-processor
mvn verify
```

### Manual Testing

```bash
# Produce test metrics
kafka-console-producer --bootstrap-server localhost:9092 --topic raw.metrics

# Consume aggregated metrics
kafka-console-consumer --bootstrap-server localhost:9092 --topic metrics.aggregated --from-beginning

# Check late data
kafka-console-consumer --bootstrap-server localhost:9092 --topic raw.metrics.late --from-beginning

# Check DLQ
kafka-console-consumer --bootstrap-server localhost:9092 --topic raw.metrics.dlq --from-beginning
```

## 📚 Documentation

- **Savepoint Protocol**: [`docs/flink-savepoint-protocol.md`](docs/flink-savepoint-protocol.md)
- **Watermark Strategy**: [`docs/watermark-strategy.md`](docs/watermark-strategy.md)
- **Stream Processor README**: [`services/stream-processor/README.md`](services/stream-processor/README.md)

## 🔗 Links

- **Flink UI**: http://localhost:8081
- **Prometheus Metrics**: http://localhost:9249/metrics
- **Flink Docs**: https://nightlies.apache.org/flink/flink-docs-stable/

---

**Status**: ✅ **READY FOR PHASE 6 CHAOS TESTING**  
**Last Updated**: 2026-07-17
