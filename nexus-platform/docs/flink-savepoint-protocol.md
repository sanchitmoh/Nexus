# Flink Savepoint Deployment Protocol

## Overview

The **Savepoint Deployment Protocol** ensures zero-downtime deployments of Flink jobs by preserving application state across job restarts. This is critical for Phase 2 delivery and Phase 6 chaos testing validation.

## Why Savepoints Matter

**Without savepoints:**
- Job restart loses all in-memory state (RollingBaseline, watermarks, window buffers)
- Anomaly detection Z-scores reset, causing false positives
- Metrics aggregations restart from scratch
- Backpressure and lag spikes during recovery

**With savepoints:**
- State preserved across deployments (baselines, watermarks, window state)
- Exactly-once processing guarantees maintained
- Sub-second recovery times
- Chaos testing can validate state recovery (Phase 6)

## Architecture

```
┌─────────────────────────────────────────────────────┐
│ CI/CD Pipeline                                      │
│                                                     │
│  1. Build JAR                                       │
│  2. Trigger savepoint via Flink REST API            │
│  3. Wait for savepoint completion (S3)              │
│  4. Cancel running job with savepoint               │
│  5. Deploy new job with --fromSavepoint             │
│  6. Verify RUNNING state                            │
└─────────────────────────────────────────────────────┘
                         │
                         ↓
┌─────────────────────────────────────────────────────┐
│ Flink Cluster                                       │
│                                                     │
│  JobManager: /jobs/{id}/savepoints                  │
│  TaskManager: RocksDB state snapshot                │
└────────────────┬────────────────────────────────────┘
                 │
                 ↓
┌─────────────────────────────────────────────────────┐
│ S3-Compatible Storage (MinIO dev, S3 prod)         │
│                                                     │
│  s3://nexus-flink-savepoints/                       │
│    └── savepoint-{job-id}-{timestamp}/              │
│        ├── _metadata                                │
│        └── {state-file-*.sst}                       │
└─────────────────────────────────────────────────────┘
```

## Configuration

### flink-conf.yaml

```yaml
# State backend (already configured)
state.backend: rocksdb
state.backend.incremental: true
state.checkpoints.dir: s3://nexus-flink-checkpoints/
state.savepoints.dir: s3://nexus-flink-savepoints/

# S3 configuration (MinIO for local dev)
s3.endpoint: http://minio:9000
s3.path.style.access: true
s3.access-key: nexus
s3.secret-key: nexus_dev_secret

# Checkpointing (already configured)
execution.checkpointing.interval: 60000
execution.checkpointing.mode: EXACTLY_ONCE
```

### Environment Variables

```bash
FLINK_HOST=flink-jobmanager         # Flink REST API host
FLINK_PORT=8081                     # Flink REST API port
SAVEPOINT_TIMEOUT=300               # Savepoint creation timeout (seconds)
DEPLOYMENT_TIMEOUT=120              # Job startup timeout (seconds)
```

## Deployment Script

### Bash (Linux/macOS)

```bash
./scripts/flink-deploy-with-savepoint.sh \
  com.nexus.stream.metrics.MetricAggregationJob \
  services/stream-processor/target/stream-processor-0.1.0-SNAPSHOT.jar
```

### PowerShell (Windows)

```powershell
.\scripts\flink-deploy-with-savepoint.ps1 `
  -JobClass com.nexus.stream.metrics.MetricAggregationJob `
  -JarPath services\stream-processor\target\stream-processor-0.1.0-SNAPSHOT.jar
```

## Script Behavior

### 1. Find Running Job

```bash
GET /jobs
GET /jobs/{id}/config  # Match by job-class
```

- If **no running job found**: Deploy fresh without savepoint
- If **multiple jobs found**: Exit with error (requires manual intervention)
- If **one job found**: Proceed with savepoint protocol

### 2. Create Savepoint

```bash
POST /jobs/{id}/savepoints
{
  "cancel-job": false
}
```

Returns `request-id` for polling.

### 3. Poll Savepoint Status

```bash
GET /jobs/{id}/savepoints/{request-id}
```

Wait for `status.id == "COMPLETED"` (up to `SAVEPOINT_TIMEOUT`).

Extract `operation.location` (e.g., `s3://nexus-flink-savepoints/savepoint-abc123-1234567890/`).

### 4. Cancel Job

```bash
PATCH /jobs/{id}?mode=cancel
```

Wait for `state == "CANCELED"` (up to 60 seconds).

### 5. Upload New JAR

```bash
POST /jars/upload
Content-Type: multipart/form-data

jarfile=@stream-processor.jar
```

Returns `filename` (JAR ID).

### 6. Deploy with Savepoint

```bash
POST /jars/{jar-id}/run
{
  "entryClass": "com.nexus.stream.metrics.MetricAggregationJob",
  "programArgs": "",
  "savepointPath": "s3://nexus-flink-savepoints/savepoint-abc123-1234567890/",
  "allowNonRestoredState": false
}
```

- `savepointPath`: S3 URI from step 3
- `allowNonRestoredState: false`: Fail if state schema mismatch (prevents data loss)

### 7. Health Check

```bash
GET /jobs/{new-job-id}
```

Wait for `state == "RUNNING"` (up to `DEPLOYMENT_TIMEOUT`).

Exit codes:
- `0`: Success
- `1`: Invalid arguments
- `2`: Multiple jobs running
- `3`: Savepoint creation failed
- `4`: Job cancellation failed
- `5`: Job deployment failed
- `6`: Health check failed

## CI/CD Integration

### GitHub Actions Example

```yaml
name: Deploy Flink Jobs

on:
  push:
    branches: [main]
    paths:
      - 'services/stream-processor/**'

jobs:
  deploy:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v3
      
      - name: Build JAR
        run: mvn clean package -pl services/stream-processor
      
      - name: Deploy Metric Aggregation Job
        env:
          FLINK_HOST: flink.production.internal
          FLINK_PORT: 8081
        run: |
          ./scripts/flink-deploy-with-savepoint.sh \
            com.nexus.stream.metrics.MetricAggregationJob \
            services/stream-processor/target/stream-processor.jar
      
      - name: Deploy Anomaly Scoring Job
        env:
          FLINK_HOST: flink.production.internal
          FLINK_PORT: 8081
        run: |
          ./scripts/flink-deploy-with-savepoint.sh \
            com.nexus.stream.anomaly.AnomalyScoringJob \
            services/stream-processor/target/stream-processor.jar
      
      - name: Deploy Log Pattern Job
        env:
          FLINK_HOST: flink.production.internal
          FLINK_PORT: 8081
        run: |
          ./scripts/flink-deploy-with-savepoint.sh \
            com.nexus.stream.logs.LogPatternMatchingJob \
            services/stream-processor/target/stream-processor.jar
```

## State Compatibility

### State Schema Evolution

Flink savepoints support schema evolution if the state descriptor remains compatible:

**Compatible changes:**
- Adding new state variables
- Renaming state variables (with `@Deprecated` mapping)
- Adding fields to serialized POJOs

**Incompatible changes (require migration):**
- Removing state variables
- Changing state types (e.g., `ValueState<Long>` → `ValueState<Double>`)
- Changing keying strategy

### Migration Strategy

If state schema is incompatible:

1. **Manual savepoint**: Trigger savepoint manually before deploying
2. **State migration job**: Deploy temporary job that reads old state, transforms, and writes new state
3. **Deploy from migrated savepoint**: Use migrated savepoint for new job

Example:

```bash
# Trigger manual savepoint
curl -X POST http://flink:8081/jobs/{id}/savepoints

# Deploy migration job (reads old state, writes new state)
./flink run --fromSavepoint s3://.../old-savepoint migration-job.jar

# Deploy new job from migration savepoint
./flink run --fromSavepoint s3://.../migration-savepoint new-job.jar
```

## Monitoring

### Savepoint Metrics

Flink exposes savepoint metrics via REST API and Prometheus:

- `flink_jobmanager_job_lastCheckpointDuration` - Checkpoint duration (ms)
- `flink_jobmanager_job_lastCheckpointSize` - Checkpoint size (bytes)
- `flink_jobmanager_job_numberOfCompletedCheckpoints` - Total checkpoints
- `flink_jobmanager_job_numberOfFailedCheckpoints` - Failed checkpoints

### Alerts

```yaml
# Prometheus AlertManager rules
groups:
  - name: flink_savepoints
    rules:
      - alert: FlinkSavepointFailure
        expr: increase(flink_jobmanager_job_numberOfFailedCheckpoints[5m]) > 2
        for: 5m
        annotations:
          summary: "Flink savepoint failures detected for job {{ $labels.job_name }}"
      
      - alert: FlinkSavepointDurationHigh
        expr: flink_jobmanager_job_lastCheckpointDuration > 120000
        for: 5m
        annotations:
          summary: "Flink savepoint duration >120s for job {{ $labels.job_name }}"
```

## Troubleshooting

### Savepoint Creation Timeout

**Symptom**: Script exits with code 3 after `SAVEPOINT_TIMEOUT` seconds.

**Causes**:
- Large state size (RocksDB snapshot slow)
- S3 write throttling
- High backpressure (operators not progressing)

**Solutions**:
- Increase `SAVEPOINT_TIMEOUT`
- Reduce checkpoint interval (`execution.checkpointing.interval`)
- Enable async snapshots (`state.backend.rocksdb.memory.managed: true`)
- Check S3 write bandwidth

### State Restoration Failed

**Symptom**: Job fails to start with `allowNonRestoredState: false` error.

**Causes**:
- State schema incompatibility
- Missing state descriptor
- State was removed but savepoint contains it

**Solutions**:
- Set `allowNonRestoredState: true` (DANGEROUS - can lose state)
- Perform state migration (see State Compatibility)
- Roll back to previous job version

### Job Stuck in INITIALIZING

**Symptom**: Job never reaches `RUNNING` state after deployment.

**Causes**:
- S3 read throttling (downloading savepoint)
- Large state restoration (RocksDB loading)
- Task slots unavailable

**Solutions**:
- Increase `DEPLOYMENT_TIMEOUT`
- Check TaskManager logs for errors
- Verify TaskManager slots available (`/taskmanagers`)

## Phase 6 Chaos Testing

The savepoint protocol enables **stateful chaos testing**:

### Test Scenarios

1. **Job Restart with State Recovery**
   ```bash
   # Trigger savepoint
   ./scripts/flink-deploy-with-savepoint.sh <job> <jar>
   
   # Verify anomaly baselines preserved
   # Verify metrics aggregations continue from last window
   ```

2. **S3 Outage During Savepoint**
   ```bash
   # Simulate S3 outage (block MinIO network)
   docker network disconnect nexus_default nexus-minio
   
   # Attempt savepoint (should timeout gracefully)
   # Verify job continues running without savepoint
   
   # Restore S3
   docker network connect nexus_default nexus-minio
   ```

3. **JobManager Failover**
   ```bash
   # Kill JobManager pod
   kubectl delete pod flink-jobmanager-0
   
   # Verify new JobManager recovers from latest checkpoint
   # Verify state continuity (baselines, watermarks)
   ```

## References

- [Flink Savepoints Documentation](https://nightlies.apache.org/flink/flink-docs-stable/docs/ops/state/savepoints/)
- [Flink REST API](https://nightlies.apache.org/flink/flink-docs-stable/docs/ops/rest_api/)
- [RocksDB State Backend](https://nightlies.apache.org/flink/flink-docs-stable/docs/ops/state/state_backends/#rocksdb-state-backend)

---

**Status**: ✅ **COMPLETE** (Phase 2 required deliverable)  
**Last Updated**: 2026-07-17  
**Owner**: Platform Team
