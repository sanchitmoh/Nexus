# k6 Contract Tests

## Overview

This directory contains **k6 contract tests** that validate end-to-end data flows through the NexusObserver platform. These tests ensure:
- Data ingestion via gRPC works
- Messages route correctly through Kafka
- Data lands in ClickHouse storage
- Deduplication (Bloom filter) works
- Alert pipelines trigger correctly

---

## Prerequisites

### 1. Install k6

#### macOS (Homebrew)
```bash
brew install k6
```

#### Linux (Debian/Ubuntu)
```bash
sudo gpg -k
sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg \
  --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69
echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" | \
  sudo tee /etc/apt/sources.list.d/k6.list
sudo apt-get update
sudo apt-get install k6
```

#### Windows (Chocolatey)
```powershell
choco install k6
```

#### Verify Installation
```bash
k6 version
```

### 2. Start Infrastructure

```bash
cd nexus-platform
docker-compose -f docker-compose.base.yml up -d
```

### 3. Start Services

```bash
# Terminal 1: Ingestion Gateway
cd services/ingestion-gateway
mvn spring-boot:run

# Terminal 2: ClickHouse Writer
cd services/clickhouse-writer
mvn spring-boot:run
```

---

## Test Suites

### 1. **Ingest End-to-End** (`ingest-e2e.js`)

**Purpose:** Validates complete ingestion pipeline from gRPC to ClickHouse.

**What it tests:**
- ✅ gRPC service accepts 1000 spans
- ✅ All spans accepted (no rejections)
- ✅ Zero duplicates (Bloom filter working)
- ✅ Spans appear in ClickHouse within 5 seconds
- ✅ gRPC p95 latency < 500ms

**Run:**
```bash
cd nexus-platform/k6/contract

# Basic run
k6 run ingest-e2e.js

# With environment variables
k6 run \
  -e INGESTION_GATEWAY_ADDR=localhost:4317 \
  -e CLICKHOUSE_HTTP_URL=http://localhost:8123 \
  ingest-e2e.js
```

**Expected Output:**
```
✓ gRPC response succeeded
✓ all spans accepted
✓ no duplicates reported
✓ ClickHouse verification passed or was skipped

checks.........................: 100.00% ✓ 4        ✗ 0
grpc_req_duration..............: avg=245ms   p(95)=450ms
iterations.....................: 1       1/s
```

---

### 2. **DLQ Routing** (`dlq-routing.js`)

**Purpose:** Validates Dead Letter Queue routing for malformed data.

**What it tests:**
- ✅ Invalid spans rejected
- ✅ Spans routed to `raw.traces.dlq` topic
- ✅ DLQ messages contain error metadata
- ✅ Valid spans still processed normally

**Run:**
```bash
k6 run dlq-routing.js
```

---

### 3. **Alert Pipeline** (`alert-pipeline.js`)

**Purpose:** Validates alert generation and correlation.

**What it tests:**
- ✅ High error rate triggers alert
- ✅ Alert appears in `alert_events` table
- ✅ Correlated alerts create incident
- ✅ Alert state transitions (OPEN → ACKNOWLEDGED → RESOLVED)

**Run:**
```bash
k6 run alert-pipeline.js
```

---

## Configuration

### Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `INGESTION_GATEWAY_ADDR` | `localhost:4317` | gRPC endpoint |
| `CLICKHOUSE_HTTP_URL` | `http://localhost:8123` | ClickHouse HTTP |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers |
| `POSTGRES_JDBC_URL` | `jdbc:postgresql://localhost:5432/nexus` | Postgres |

### Thresholds

Defined in each test file:
```javascript
export const options = {
  thresholds: {
    checks: ['rate==1.0'],             // 100% checks pass
    grpc_req_duration: ['p(95)<500'],  // p95 < 500ms
    http_req_failed: ['rate<0.01'],    // <1% failures
  },
};
```

---

## Running Tests

### Single Test
```bash
cd nexus-platform/k6/contract
k6 run ingest-e2e.js
```

### All Tests
```bash
cd nexus-platform/k6/contract
for test in *.js; do
  echo "Running $test..."
  k6 run "$test"
done
```

### With Custom VUs (Load Testing)
```bash
k6 run --vus 10 --duration 30s ingest-e2e.js
```

### Output to JSON
```bash
k6 run --out json=results.json ingest-e2e.js
```

### Output to InfluxDB (Grafana)
```bash
k6 run --out influxdb=http://localhost:8086/k6 ingest-e2e.js
```

---

## CI Integration

### GitHub Actions

```yaml
- name: Install k6
  run: |
    curl https://github.com/grafana/k6/releases/download/v0.48.0/k6-v0.48.0-linux-amd64.tar.gz -L | tar xvz
    sudo cp k6-v0.48.0-linux-amd64/k6 /usr/local/bin

- name: Run k6 Contract Tests
  run: |
    cd nexus-platform/k6/contract
    k6 run ingest-e2e.js
```

---

## Troubleshooting

### Problem: gRPC connection refused

```
ERRO[0000] connection refused
```

**Solution:**
```bash
# Verify ingestion-gateway is running
curl http://localhost:8080/actuator/health

# Check gRPC port
lsof -i :4317  # macOS/Linux
netstat -ano | findstr :4317  # Windows
```

---

### Problem: ClickHouse table not found

```
Code: 60. DB::Exception: Table nexus.traces doesn't exist
```

**Solution:**
```bash
# Run ClickHouse init scripts
cd nexus-platform/scripts/clickhouse-init
clickhouse-client --multiquery < init.sql

# Or manually
clickhouse-client < 00_create_database.sql
clickhouse-client < 10_traces.sql
clickhouse-client < 20_metrics.sql
clickhouse-client < 40_logs.sql
```

---

### Problem: Proto file not found

```
Error: Unable to load nexus/ingestion/v1/telemetry.proto
```

**Solution:**
```bash
# Ensure proto files are compiled
cd nexus-platform/shared/shared-proto
mvn clean install

# Or run test from correct directory
cd nexus-platform/k6/contract  # Must be here
k6 run ingest-e2e.js
```

---

### Problem: Spans not appearing in ClickHouse

```
✗ ClickHouse verification passed or was skipped
```

**Causes:**
1. ClickHouse Writer not running
2. Kafka topic missing
3. Consumer lag
4. ClickHouse connection issue

**Solution:**
```bash
# Check ClickHouse Writer logs
cd services/clickhouse-writer
mvn spring-boot:run

# Check Kafka topics
kafka-topics.sh --list --bootstrap-server localhost:9092

# Query ClickHouse directly
clickhouse-client --query "SELECT count() FROM nexus.traces WHERE trace_id = 'trace-12345'"
```

---

## Test Data Cleanup

After running tests, clean up test data:

```sql
-- ClickHouse
ALTER TABLE nexus.traces DELETE WHERE tenant_id = 'tenant-k6';
ALTER TABLE nexus.metrics DELETE WHERE tenant_id = 'tenant-k6';
ALTER TABLE nexus.logs DELETE WHERE tenant_id = 'tenant-k6';

-- PostgreSQL
DELETE FROM alert_events WHERE tenant_id = (SELECT tenant_id FROM tenants WHERE tenant_key = 'tenant-k6');
DELETE FROM tenants WHERE tenant_key = 'tenant-k6';
```

---

## Test Development

### Creating a New Test

1. **Create file:**
   ```bash
   touch nexus-platform/k6/contract/my-test.js
   ```

2. **Template:**
   ```javascript
   import grpc from 'k6/net/grpc';
   import { check } from 'k6';

   export const options = {
     vus: 1,
     iterations: 1,
     thresholds: {
       checks: ['rate==1.0'],
     },
   };

   export default function () {
     const client = new grpc.Client();
     client.load(['../../shared/shared-proto/src/main/proto'], 'nexus/ingestion/v1/telemetry.proto');
     client.connect(__ENV.INGESTION_GATEWAY_ADDR || 'localhost:4317', {
       plaintext: true,
     });

     const response = client.invoke('nexus.ingestion.v1.TelemetryService/ExportTraces', {
       spans: [/* ... */],
     });

     check(response, {
       'request succeeded': (r) => !r.error,
     });

     client.close();
   }
   ```

3. **Run:**
   ```bash
   k6 run my-test.js
   ```

---

## Best Practices

### ✅ DO

1. **Use unique trace IDs per run:**
   ```javascript
   const traceId = `trace-${Date.now()}`;
   ```

2. **Check for errors first:**
   ```javascript
   check(response, {
     'no error': (r) => !r.error,
     'status OK': (r) => r && r.message && r.message.status === 'OK',
   });
   ```

3. **Use environment variables for config:**
   ```javascript
   const addr = __ENV.INGESTION_GATEWAY_ADDR || 'localhost:4317';
   ```

4. **Add meaningful check descriptions:**
   ```javascript
   check(response, {
     'all 1000 spans accepted': (r) => r.message.result.accepted === 1000,
   });
   ```

### ❌ DON'T

1. **Don't hardcode endpoints:**
   ```javascript
   // ❌ Bad
   client.connect('localhost:4317');
   
   // ✅ Good
   client.connect(__ENV.INGESTION_GATEWAY_ADDR || 'localhost:4317');
   ```

2. **Don't use production tenant IDs:**
   ```javascript
   // ❌ Bad
   tenant_id: 'acme-corp',
   
   // ✅ Good
   tenant_id: 'tenant-k6',
   ```

3. **Don't skip cleanup:**
   ```javascript
   // ✅ Always close connections
   client.close();
   ```

---

## Performance Metrics

### Baseline Expectations

| Metric | Target | Acceptance |
|--------|--------|------------|
| gRPC p95 latency | <250ms | <500ms |
| Spans accepted | 1000 | 1000 |
| Duplicates | 0 | 0 |
| ClickHouse write latency | <3s | <5s |
| Check pass rate | 100% | 100% |

---

## References

- [k6 Documentation](https://k6.io/docs/)
- [k6 gRPC Guide](https://k6.io/docs/javascript-api/k6-net-grpc/)
- [k6 Thresholds](https://k6.io/docs/using-k6/thresholds/)
- [NexusObserver Implementation Plan](../../doc/implementation_plan.md)
- [Integration Tests](../INTEGRATION_TESTS.md)

---

## Quick Reference

```bash
# Install k6
brew install k6  # macOS
choco install k6  # Windows

# Run test
k6 run ingest-e2e.js

# With custom config
k6 run -e INGESTION_GATEWAY_ADDR=localhost:4317 ingest-e2e.js

# Load test (10 VUs, 30 seconds)
k6 run --vus 10 --duration 30s ingest-e2e.js

# Output to JSON
k6 run --out json=results.json ingest-e2e.js
```
