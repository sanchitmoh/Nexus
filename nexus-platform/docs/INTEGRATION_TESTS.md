# Integration Test Suite

## Overview

This document describes the comprehensive integration test suite for the NexusObserver platform. Integration tests verify end-to-end functionality using real infrastructure components via Testcontainers.

## Test Architecture

### Test Containers Strategy

All integration tests use **Testcontainers** to spin up real infrastructure:
- PostgreSQL 16 for relational data
- Kafka (Confluent) for streaming
- ClickHouse for OLAP storage
- Redis for caching and rate limiting
- Neo4j for graph topology

### Naming Convention

Integration tests follow the **`*IT.java`** naming pattern:
- `IngestionGatewayApplicationIT.java`
- `PostgresAlertStoreIT.java`
- `ClickHouseWriterIT.java`
- `AuditLedgerIT.java`
- `TopologyGraphIT.java`

This allows Maven Failsafe plugin to distinguish them from unit tests (`*Test.java`).

---

## Test Inventory

### ✅ Service-Level Integration Tests

| Service | Test File | What It Tests | Status |
|---------|-----------|---------------|--------|
| **ingestion-gateway** | `IngestionGatewayApplicationIT` | Full REST API, Flyway migrations, Kafka routing, rate limiting | ✅ COMPLETE |
| **alert-engine** | `AlertEngineApplicationIT` | CQRS event sourcing, snapshot store, tenant isolation | ✅ COMPLETE |
| **alert-engine** | `PostgresAlertStoreIT` | Event store, snapshot store, incident store with real Postgres | ✅ COMPLETE |
| **clickhouse-writer** | `ClickHouseWriterIT` | Kafka → ClickHouse pipeline, compression codecs | ✅ COMPLETE |
| **audit-service** | `AuditLedgerIT` | Hash-chain integrity, concurrent appends, tamper detection | ✅ COMPLETE |
| **query-api** | `QueryIncidentsIT` | Tenant-scoped queries, multi-tenant isolation | ✅ COMPLETE |
| **graph-service** | `TopologyGraphIT` | Blast radius computation, Neo4j graph operations | ✅ COMPLETE |
| **stream-processor** | `StreamProcessorIT` | Kafka consumption, watermarking, out-of-order events | ✅ COMPLETE |
| **notification-service** | `NotificationServiceIT` | Incident routing, PagerDuty/Slack integration | ✅ COMPLETE |

---

## Running Integration Tests

### Prerequisites

**Docker must be running** - Testcontainers requires Docker to spin up containers.

```bash
# Verify Docker is running
docker ps
```

### Run All Integration Tests

```bash
# From nexus-platform root
mvn verify

# Or specifically run integration tests
mvn failsafe:integration-test failsafe:verify
```

### Run Single Service IT

```bash
# Ingestion Gateway
cd services/ingestion-gateway
mvn verify

# Alert Engine
cd services/alert-engine
mvn verify -Dspring.profiles.active=postgres
```

### Run Specific Test Class

```bash
mvn verify -Dit.test=IngestionGatewayApplicationIT
```

### Run with Verbose Output

```bash
mvn verify -X
```

---

## Test Execution Phases

### 1. **Pre-Integration Test (pre-integration-test)**
- Testcontainers starts Docker containers
- Postgres, Kafka, ClickHouse, Redis, Neo4j spin up
- Schema migrations apply (Flyway)
- Test data seeding

### 2. **Integration Test (integration-test)**
- Tests execute against real infrastructure
- Full request/response cycles
- End-to-end data flows
- Concurrent operations

### 3. **Post-Integration Test (post-integration-test)**
- Containers shut down
- Resources cleaned up
- Test reports generated

### 4. **Verify (verify)**
- Test results analyzed
- Build fails if any IT fails
- Coverage reports generated

---

## Key Test Scenarios

### 1. **Ingestion Gateway IT**

**File:** `IngestionGatewayApplicationIT.java`

**Tests:**
- ✅ Spring Boot context loads with all dependencies
- ✅ Flyway migrations apply (V1-V9 verified)
- ✅ REST API `/v1/ingest/spans` accepts telemetry
- ✅ Messages route to correct Kafka topic (`raw.traces`)
- ✅ Rate limiting enforces per-tenant quotas
- ✅ Prometheus metrics endpoint exposes telemetry
- ✅ Health checks return UP status

**Example:**
```java
@Test
void ingestSpanViaRestApiRoutesToKafka() {
    ResponseEntity<String> response = restTemplate.postForEntity(
        "/v1/ingest/spans", spanPayload, String.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    
    // Verify in Kafka
    ConsumerRecords<> records = consumer.poll(Duration.ofSeconds(10));
    assertThat(records.count()).isGreaterThanOrEqualTo(1);
}
```

---

### 2. **Alert Engine IT**

**Files:** 
- `AlertEngineApplicationIT.java`
- `PostgresAlertStoreIT.java`

**Tests:**
- ✅ CQRS event sourcing with monotonic versions
- ✅ Snapshot store upsert idempotency
- ✅ `loadOpen()` filters RESOLVED alerts
- ✅ Tenant isolation in multi-tenant queries
- ✅ Optimistic concurrency UNIQUE constraint
- ✅ Incident store with JSONB detail column
- ✅ Event stream reconstruction

**Example:**
```java
@Test
void snapshotUpsertReplacesInPlace() {
    snapshotStore.upsert(state("alert-1", OPEN), 1);
    snapshotStore.upsert(state("alert-1", RESOLVED), 2);
    
    AlertState loaded = snapshotStore.load("alert-1").orElseThrow();
    assertThat(loaded.status()).isEqualTo(RESOLVED);
}
```

---

### 3. **ClickHouse Writer IT**

**File:** `ClickHouseWriterIT.java`

**Tests:**
- ✅ Kafka → ClickHouse pipeline (1000 spans)
- ✅ Compression codecs (DoubleDelta, T64, ZSTD)
- ✅ Schema creation (MergeTree engine)
- ✅ Query performance (trace_id filtering)
- ✅ Awaitility polling for async writes

**Example:**
```java
@Test
void landsProducedSpansInClickHouse() {
    producer.send(new ProducerRecord<>("raw.traces", spanJson));
    
    Awaitility.await().atMost(Duration.ofSeconds(60))
        .untilAsserted(() -> {
            Long count = jdbc.queryForObject(
                "SELECT count() FROM nexus.traces WHERE trace_id = ?", 
                Long.class, traceId);
            assertThat(count).isGreaterThanOrEqualTo(1000L);
        });
}
```

---

### 4. **Audit Ledger IT**

**File:** `AuditLedgerIT.java`

**Tests:**
- ✅ Hash-chain integrity verification
- ✅ Tamper detection (payload mutation fails verify)
- ✅ Concurrent appends (40 threads, pg_advisory_lock)
- ✅ Per-tenant chain isolation
- ✅ Transactional consistency

**Example:**
```java
@Test
void buildsIntactChainAndDetectsTamper() {
    for (int i = 0; i < 5; i++) {
        ledger.append(new AuditEvent("tenant-x", "INCIDENT", ...));
    }
    assertThat(ledger.verify("tenant-x")).isTrue();
    
    // Tamper with payload
    jdbc.update("UPDATE audit_ledger SET payload = '{\"tampered\":true}'");
    assertThat(ledger.verify("tenant-x")).isFalse();
}
```

---

### 5. **Graph Service IT**

**File:** `TopologyGraphIT.java`

**Tests:**
- ✅ Blast radius computation (transitive dependencies)
- ✅ Idempotent edge upserts (MERGE clause)
- ✅ Tenant isolation in Neo4j graph
- ✅ Service topology queries

**Example:**
```java
@Test
void computesTransitiveBlastRadiusAndUpsertsIdempotently() {
    graph.upsertEdge("tenant-a", "checkout", "payments");
    graph.upsertEdge("tenant-a", "payments", "ledger");
    
    assertThat(graph.blastRadius("tenant-a", "checkout", 5))
        .containsExactly("ledger", "payments");
}
```

---

## Maven Configuration

### Parent POM (`nexus-platform/pom.xml`)

```xml
<build>
    <pluginManagement>
        <plugins>
            <!-- Surefire: Unit tests (*Test.java) -->
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-surefire-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>**/*IT.java</exclude>
                    </excludes>
                </configuration>
            </plugin>

            <!-- Failsafe: Integration tests (*IT.java) -->
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-failsafe-plugin</artifactId>
                <executions>
                    <execution>
                        <goals>
                            <goal>integration-test</goal>
                            <goal>verify</goal>
                        </goals>
                    </execution>
                </executions>
                <configuration>
                    <includes>
                        <include>**/*IT.java</include>
                    </includes>
                </configuration>
            </plugin>
        </plugins>
    </pluginManagement>
</build>
```

---

## CI/CD Integration

Integration tests run automatically in the **CI pipeline** after unit tests pass:

```yaml
# .github/workflows/ci.yml
jobs:
  integration-tests:
    runs-on: ubuntu-latest
    needs: build-and-test
    
    steps:
      - name: Run Integration Tests
        run: |
          cd nexus-platform
          mvn verify -DskipUTs=true
```

---

## Testcontainers Configuration

### Shared Test Utilities

**File:** `shared-testutils/src/main/java/.../NexusPlatformContainers.java`

```java
public final class NexusPlatformContainers {
    public static final ConfluentKafkaContainer KAFKA = 
        new ConfluentKafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.2"));
    
    public static final PostgreSQLContainer<?> POSTGRES = 
        new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("nexus")
            .withUsername("nexus")
            .withPassword("nexus_dev");
    
    public static final ClickHouseContainer CLICKHOUSE = 
        new ClickHouseContainer(DockerImageName.parse("clickhouse/clickhouse-server:24.12"))
            .withUsername("nexus")
            .withPassword("nexus_dev");
    
    public static final GenericContainer<?> REDIS = 
        new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);
    
    public static void registerProperties(DynamicPropertyRegistry registry) {
        start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("nexus.redis.host", REDIS::getHost);
        // ...
    }
}
```

### Usage in Tests

```java
@SpringBootTest
class MyServiceIT {
    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.registerProperties(registry);
    }
    
    @Test
    void testWithRealInfrastructure() { /* ... */ }
}
```

---

## Troubleshooting

### Problem: Tests timeout waiting for containers

**Cause:** Docker not running or insufficient resources.

**Solution:**
```bash
# Check Docker
docker ps

# Increase Docker memory (Docker Desktop > Settings > Resources)
# Minimum: 4GB RAM, 2 CPUs
```

---

### Problem: Port conflicts (address already in use)

**Cause:** Previous containers still running.

**Solution:**
```bash
# Stop all containers
docker stop $(docker ps -aq)

# Remove orphaned containers
docker container prune -f
```

---

### Problem: Testcontainers Ryuk fails to start

**Cause:** Firewall blocking Ryuk container (resource cleanup).

**Solution:**
```bash
# Disable Ryuk (not recommended for local dev)
export TESTCONTAINERS_RYUK_DISABLED=true

# Or whitelist Ryuk in firewall
```

---

### Problem: Tests pass locally but fail in CI

**Cause:** CI environment has different timing/resources.

**Solution:**
```java
// Use longer timeouts in CI
Awaitility.await()
    .atMost(Duration.ofSeconds(120)) // 2x local timeout
    .pollInterval(Duration.ofSeconds(5))
    .untilAsserted(() -> { /* ... */ });
```

---

## Test Data Management

### Flyway Migrations for Tests

Integration tests use **production migrations** to ensure schema parity:

```java
@BeforeAll
static void setUp() throws Exception {
    try (var connection = dataSource.getConnection()) {
        ScriptUtils.executeSqlScript(connection, 
            new ClassPathResource("db/migration/V1__init_tenants.sql"));
        ScriptUtils.executeSqlScript(connection, 
            new ClassPathResource("db/migration/V2__init_services.sql"));
        // ... V3-V9
    }
}
```

Or use a consolidated test schema:

```java
// alert-engine: db/alert-store-it.sql
ScriptUtils.executeSqlScript(connection, 
    new ClassPathResource("db/alert-store-it.sql"));
```

### Test Data Isolation

Each test uses unique IDs to prevent conflicts:

```java
String alertId = "alert-test-" + System.currentTimeMillis();
```

Or use `@DirtiesContext` for full context refresh:

```java
@Test
@DirtiesContext
void testThatMutatesGlobalState() { /* ... */ }
```

---

## Performance Metrics

### Test Execution Times (Approximate)

| Test Suite | Duration | Containers |
|------------|----------|------------|
| `IngestionGatewayApplicationIT` | 45s | Postgres, Kafka, Redis |
| `PostgresAlertStoreIT` | 12s | Postgres |
| `ClickHouseWriterIT` | 90s | Kafka, ClickHouse |
| `AuditLedgerIT` | 18s | Postgres |
| `TopologyGraphIT` | 15s | Neo4j |
| **Total (parallel)** | ~3min | All containers |

### Optimization Tips

1. **Reuse containers across tests:**
   ```java
   @Container
   static final PostgreSQLContainer<?> POSTGRES = /* ... */;
   ```

2. **Use singleton containers:**
   ```java
   public static synchronized void start() {
       if (started) return;
       POSTGRES.start();
       started = true;
   }
   ```

3. **Parallel test execution:**
   ```xml
   <configuration>
       <parallel>methods</parallel>
       <threadCount>4</threadCount>
   </configuration>
   ```

---

## Coverage Reports

### Generate Integration Test Coverage

```bash
# Run with JaCoCo
mvn verify -Pcoverage

# View report
open target/site/jacoco-it/index.html
```

### Coverage Goals

| Component | Target Coverage |
|-----------|----------------|
| Adapters (Postgres, ClickHouse) | 90%+ |
| API Controllers | 80%+ |
| Kafka Consumers/Producers | 85%+ |
| Domain Logic | 95%+ |

---

## References

- [Testcontainers Documentation](https://www.testcontainers.org/)
- [Maven Failsafe Plugin](https://maven.apache.org/surefire/maven-failsafe-plugin/)
- [Spring Boot Testing](https://docs.spring.io/spring-boot/reference/testing/index.html)
- [Awaitility](https://github.com/awaitility/awaitility)
- [AssertJ](https://assertj.github.io/doc/)
- [NexusObserver Implementation Plan](../doc/implementation_plan.md)
- [CI Workflow Documentation](../.github/workflows/README.md)
