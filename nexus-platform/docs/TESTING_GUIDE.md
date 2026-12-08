# Testing Guide

## Quick Start

```bash
# Run all tests (unit + integration)
mvn verify

# Run only unit tests
mvn test

# Run only integration tests
mvn verify -DskipUTs=true

# Run specific integration test
mvn verify -Dit.test=IngestionGatewayApplicationIT
```

---

## Test Types

### Unit Tests (`*Test.java`)
- Fast, isolated, no external dependencies
- Mock all external services
- Run with `mvn test`
- Executed by Maven Surefire plugin

### Integration Tests (`*IT.java`)
- Full stack with real infrastructure (Testcontainers)
- PostgreSQL, Kafka, ClickHouse, Redis, Neo4j
- Run with `mvn verify`
- Executed by Maven Failsafe plugin

---

## Prerequisites

### Docker
Integration tests require Docker for Testcontainers:

```bash
# Verify Docker is running
docker ps

# If not installed, see: https://docs.docker.com/get-docker/
```

### Resources
Minimum Docker configuration:
- **Memory:** 4GB
- **CPUs:** 2 cores
- **Disk:** 20GB free space

---

## Running Tests

### All Services

```bash
cd nexus-platform

# Clean build + all tests
mvn clean verify

# Skip integration tests (faster)
mvn clean install -DskipITs

# Skip unit tests (only ITs)
mvn verify -DskipUTs=true
```

### Single Service

```bash
# Ingestion Gateway
cd services/ingestion-gateway
mvn verify

# Alert Engine
cd services/alert-engine
mvn verify -Dspring.profiles.active=postgres

# ClickHouse Writer
cd services/clickhouse-writer
mvn verify
```

### Specific Test Class

```bash
# Unit test
mvn test -Dtest=AlertAggregateTest

# Integration test
mvn verify -Dit.test=PostgresAlertStoreIT

# Multiple tests
mvn verify -Dit.test=PostgresAlertStoreIT,ClickHouseWriterIT
```

### Specific Test Method

```bash
mvn verify -Dit.test=PostgresAlertStoreIT#appendsAndReloadsEventStreamInOrderWithMonotonicVersions
```

---

## Test Execution Flow

```
mvn verify
│
├── compile                    # Compile main code
├── test-compile               # Compile test code
├── test (Surefire)           # Run *Test.java (unit tests)
├── package                    # Build JAR
├── pre-integration-test       # Testcontainers start
├── integration-test (Failsafe) # Run *IT.java (integration tests)
├── post-integration-test      # Testcontainers stop
└── verify                     # Check test results
```

---

## Integration Test Inventory

| Service | Test File | Infrastructure |
|---------|-----------|----------------|
| **ingestion-gateway** | `IngestionGatewayApplicationIT` | Postgres, Kafka, Redis |
| **alert-engine** | `AlertEngineApplicationIT` | Postgres |
| **alert-engine** | `PostgresAlertStoreIT` | Postgres |
| **clickhouse-writer** | `ClickHouseWriterIT` | Kafka, ClickHouse |
| **audit-service** | `AuditLedgerIT` | Postgres |
| **query-api** | `QueryIncidentsIT` | Postgres |
| **graph-service** | `TopologyGraphIT` | Neo4j |
| **stream-processor** | `StreamProcessorIT` | Kafka |
| **notification-service** | `NotificationServiceIT` | Kafka |

**Total:** 9 integration test suites

---

## Test Output

### Console

```bash
[INFO] -------------------------------------------------------
[INFO]  T E S T S
[INFO] -------------------------------------------------------
[INFO] Running com.nexus.alert.store.PostgresAlertStoreIT
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 12.345 s
[INFO]
[INFO] Results:
[INFO]
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
```

### Reports

```bash
# Surefire (unit tests)
nexus-platform/services/*/target/surefire-reports/

# Failsafe (integration tests)
nexus-platform/services/*/target/failsafe-reports/

# HTML reports
open services/ingestion-gateway/target/surefire-reports/index.html
```

---

## Debugging Tests

### Enable Debug Logging

```bash
# Maven debug
mvn verify -X

# Test debug output
mvn verify -Dorg.slf4j.simpleLogger.defaultLogLevel=DEBUG
```

### Run Single Test in Debug Mode

```bash
mvn verify -Dit.test=PostgresAlertStoreIT -Dmaven.failsafe.debug
# Then attach debugger to port 5005
```

### Keep Containers Running

```java
@Container
static final PostgreSQLContainer<?> POSTGRES = 
    new PostgreSQLContainer<>("postgres:16-alpine")
        .withReuse(true);  // Keep container between runs

// Terminal:
export TESTCONTAINERS_REUSE_ENABLE=true
```

---

## Common Issues

### 1. Docker Not Running

```
ERROR: Cannot connect to Docker daemon
```

**Solution:**
```bash
# Start Docker Desktop (macOS/Windows)
# Or start Docker service (Linux)
sudo systemctl start docker
```

---

### 2. Port Conflicts

```
ERROR: Address already in use
```

**Solution:**
```bash
# Find process using port
lsof -i :5432  # macOS/Linux
netstat -ano | findstr :5432  # Windows

# Stop containers
docker stop $(docker ps -aq)
```

---

### 3. Container Start Timeout

```
org.testcontainers.containers.ContainerLaunchException: Timed out waiting for container
```

**Solution:**
```bash
# Increase Docker resources (Settings > Resources)
# Or increase timeout
@Container(startupTimeout = Duration.ofMinutes(5))
```

---

### 4. Tests Pass Locally, Fail in CI

**Causes:**
- Different timing/resources
- Missing environment variables
- Network restrictions

**Solutions:**
```java
// Longer timeouts for CI
Awaitility.await()
    .atMost(Duration.ofSeconds(120))  // 2x local
    .pollInterval(Duration.ofSeconds(5))
    .untilAsserted(() -> { /* ... */ });
```

---

### 5. Flyway Checksum Mismatch

```
ERROR: Validate failed: Migration checksum mismatch
```

**Solution:**
```bash
# Ensure consistent line endings
git config core.autocrlf input
git checkout -- nexus-platform/services/ingestion-gateway/src/main/resources/db/migration/*.sql

# Or repair
cd services/ingestion-gateway
mvn flyway:repair
```

---

## CI Pipeline

Integration tests run automatically in GitHub Actions:

```yaml
# .github/workflows/ci.yml
jobs:
  build-and-test:
    runs-on: ubuntu-latest
    steps:
      - name: Run Integration Tests
        run: mvn verify -DskipUTs=true
```

**Pipeline stages:**
1. Unit tests (`mvn test`)
2. Build (`mvn package`)
3. Integration tests (`mvn verify`)
4. Test reports uploaded as artifacts

---

## Test Data

### Shared Test Utilities

All integration tests use `shared-testutils` for container management:

```java
import com.nexus.shared.testutils.NexusPlatformContainers;

@SpringBootTest
class MyServiceIT {
    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.registerProperties(registry);
    }
}
```

### Test Fixtures

```java
// Create test data
AlertState alert = new AlertState(
    "alert-test-" + System.currentTimeMillis(),  // Unique ID
    "tenant-test",
    "service-test",
    "rule-test",
    AlertSeverity.HIGH,
    AlertStatus.OPEN,
    "Test alert",
    0.85,
    1,
    "event-1",
    null,
    List.of("service-test"),
    List.of(0.1),
    Instant.now(),
    Instant.now()
);
```

### Database Schema

Integration tests use **production Flyway migrations**:

```java
// alert-engine: db/alert-store-it.sql
ScriptUtils.executeSqlScript(connection, 
    new ClassPathResource("db/alert-store-it.sql"));
```

---

## Performance

### Execution Times

| Test Suite | Duration | Speedup |
|------------|----------|---------|
| Unit tests (all) | 8s | - |
| Integration tests (sequential) | 4m 30s | - |
| Integration tests (parallel) | 2m 45s | 1.6x |

### Parallel Execution

```xml
<!-- pom.xml -->
<plugin>
    <artifactId>maven-failsafe-plugin</artifactId>
    <configuration>
        <parallel>methods</parallel>
        <threadCount>4</threadCount>
    </configuration>
</plugin>
```

---

## Best Practices

### ✅ DO

1. **Use unique test data IDs**
   ```java
   String id = "test-" + System.currentTimeMillis();
   ```

2. **Clean up after tests**
   ```java
   @AfterEach
   void tearDown() {
       jdbc.update("DELETE FROM test_table WHERE id LIKE 'test-%'");
   }
   ```

3. **Use Awaitility for async**
   ```java
   Awaitility.await().atMost(Duration.ofSeconds(10))
       .untilAsserted(() -> assertThat(count).isGreaterThan(0));
   ```

4. **Test real scenarios**
   ```java
   // ✅ Good: End-to-end flow
   @Test
   void ingestSpanRoutesToKafkaAndLandsInClickHouse() { /* ... */ }
   
   // ❌ Bad: Just context loads
   @Test
   void contextLoads() { /* ... */ }
   ```

### ❌ DON'T

1. **Don't hardcode ports**
   ```java
   // ❌ Bad
   String url = "jdbc:postgresql://localhost:5432/nexus";
   
   // ✅ Good
   String url = POSTGRES.getJdbcUrl();
   ```

2. **Don't skip cleanup**
   ```java
   // ❌ Bad: Leaves data for next test
   
   // ✅ Good: Clean slate
   @BeforeEach
   void setUp() {
       jdbc.update("TRUNCATE TABLE test_table CASCADE");
   }
   ```

3. **Don't use Thread.sleep()**
   ```java
   // ❌ Bad
   producer.send(record);
   Thread.sleep(5000);
   
   // ✅ Good
   Awaitility.await().atMost(Duration.ofSeconds(10))
       .until(() -> consumer.poll(Duration.ofMillis(100)).count() > 0);
   ```

---

## References

- **Full Documentation:** [INTEGRATION_TESTS.md](INTEGRATION_TESTS.md)
- **Testcontainers:** https://www.testcontainers.org/
- **Maven Failsafe:** https://maven.apache.org/surefire/maven-failsafe-plugin/
- **AssertJ:** https://assertj.github.io/doc/
- **Awaitility:** https://github.com/awaitility/awaitility
- **CI Pipeline:** [../.github/workflows/README.md](../.github/workflows/README.md)
