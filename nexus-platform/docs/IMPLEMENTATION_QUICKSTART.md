# NexusObserver Gap Implementation - Quick Start Guide

**Purpose:** Actionable implementation guide for the remaining 9% of NexusObserver v5.0

---

## Overview

**Current Status:** 91% Complete  
**Remaining Work:** 6-8 days  
**Primary Gap:** Helm chart templates (55 files)

---

## Priority 1: Helm Chart Templates (Week 1)

### Template Creation Pattern

Use `ingestion-gateway/` as the reference implementation. Every service needs:

1. **deployment.yaml** - Standard pattern:
   ```yaml
   - Security context (non-root, read-only FS, capabilities dropped)
   - Three probes (liveness, readiness, startup)
   - Environment variables from ConfigMap + Secrets
   - Resource limits/requests
   - Topology spread constraints
   - Prometheus annotations
   ```

2. **service.yaml** - Standard pattern:
   ```yaml
   - ClusterIP or LoadBalancer type
   - All exposed ports (HTTP, gRPC, metrics)
   - Prometheus service discovery annotations
   - Session affinity if stateful
   ```

3. **configmap.yaml** - Service-specific configuration

4. **hpa.yaml** - If service needs autoscaling

5. **serviceaccount.yaml** - RBAC identity

### Implementation Order

**Day 1: ClickHouse Writer (2 hours)**
```bash
cd helm/charts/nexus-platform/templates
mkdir clickhouse-writer
# Copy ingestion-gateway templates as base
cp ingestion-gateway/*.yaml clickhouse-writer/
# Modify: change component name, ports (8080, 9090), environment variables
```

**Key Changes for ClickHouse Writer:**
- Remove gRPC port (4317)
- Add environment variables:
  - `CLICKHOUSE_URL`, `CLICKHOUSE_USERNAME`, `CLICKHOUSE_PASSWORD`
  - `BATCH_SIZE`, `FLUSH_INTERVAL_MS`
- ConfigMap: Batch size (10000), flush interval (5000ms)

**Day 1: Query API (2.5 hours)**
```bash
mkdir query-api
cp ingestion-gateway/*.yaml query-api/
# Add ingress.yaml for external access
```

**Key Changes for Query API:**
- Add `ingress.yaml` with TLS configuration
- Add environment variables:
  - Query timeouts
  - Cache configuration (Redis)
- ConfigMap: Query limits, pagination defaults

**Day 2: Flink (4 hours)**
```bash
mkdir flink
```

**Flink is unique - needs separate JobManager and TaskManager:**

`flink/jobmanager-deployment.yaml`:
- Single replica (1)
- Environment: `FLINK_PROPERTIES` with jobmanager.rpc.address
- Ports: 8081 (UI), 6123 (RPC), 9249 (metrics)
- Mount flink-conf.yaml ConfigMap

`flink/taskmanager-deployment.yaml`:
- Multiple replicas (3)
- Environment: `FLINK_PROPERTIES` with task slots
- Ports: 9249 (metrics)
- Mount flink-conf.yaml ConfigMap

`flink/pvc-checkpoints.yaml`:
- PersistentVolumeClaim for RocksDB checkpoints
- StorageClass from values.yaml
- Size: 50Gi

`flink/pvc-savepoints.yaml`:
- Separate PVC for savepoints
- Size: 100Gi

`flink/configmap.yaml`:
- Complete flink-conf.yaml content
- S3 checkpoint configuration
- Parallelism settings

**Day 3: AI Orchestrator (3 hours)**
```bash
mkdir ai-orchestrator
```

**AI Orchestrator is unique - needs API and Worker deployments:**

`ai-orchestrator/api-deployment.yaml`:
- Replicas: 2
- Ports: 8080, 9090
- Command: `["api"]`
- Environment: Temporal, LiteLLM, Milvus connection strings

`ai-orchestrator/worker-deployment.yaml`:
- Replicas: 3
- No exposed ports (background worker)
- Command: `["worker"]`
- Same environment as API

**Day 3: Vector Indexer (1.5 hours)**
```bash
mkdir vector-indexer
cp clickhouse-writer/*.yaml vector-indexer/
# Modify for vector-indexer specifics
```

**Key Changes:**
- Environment: Milvus URI, embedding model settings
- ConfigMap: Batch size for embeddings, collection settings

**Day 4: Graph Service (1.5 hours)**
```bash
mkdir graph-service
cp clickhouse-writer/*.yaml graph-service/
```

**Key Changes:**
- Environment: Neo4j connection string
- ConfigMap: GDS algorithm settings

**Day 4: Alert Engine (1.5 hours)**
```bash
mkdir alert-engine
cp ingestion-gateway/*.yaml alert-engine/
```

**Day 4: Audit Service (1.5 hours)**
```bash
mkdir audit-service
cp clickhouse-writer/*.yaml audit-service/
```

**Day 4: Notification Service (1.5 hours)**
```bash
mkdir notification-service
cp clickhouse-writer/*.yaml notification-service/
```

**Key Changes:**
- Environment: PagerDuty, Slack webhook URLs

**Day 5: Network Policies (1 hour)**
```bash
mkdir network-policies
```

Create 3 files:

`network-policies/default-deny.yaml`:
```yaml
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: default-deny-all
spec:
  podSelector: {}
  policyTypes:
  - Ingress
  - Egress
```

`network-policies/allow-ingestion.yaml`:
```yaml
# Allow external traffic to ingestion-gateway
# Allow ingestion-gateway → Kafka, PostgreSQL, Redis
```

`network-policies/allow-internal.yaml`:
```yaml
# Allow internal service-to-service traffic
# Allow services → dependencies (Kafka, databases)
```

**Day 5: Service Monitors (2 hours)**
```bash
mkdir -p ingestion-gateway/servicemonitor.yaml
# Repeat for 8 other services
```

Standard ServiceMonitor pattern:
```yaml
apiVersion: monitoring.coreos.com/v1
kind: ServiceMonitor
metadata:
  name: {{ include "nexus-platform.fullname" . }}-ingestion-gateway
spec:
  selector:
    matchLabels:
      app.kubernetes.io/component: ingestion-gateway
  endpoints:
  - port: metrics
    interval: 30s
    path: /actuator/prometheus
```

---

## Priority 2: Pact Contract Tests (Week 2)

### Consumer Test Pattern

Location: `pacts/consumers/<service>/src/test/java/com/nexus/pact/`

**Query API → ClickHouse** (`QueryApiClickHouseTest.java`):

```java
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "clickhouse", port = "8123")
public class QueryApiClickHouseTest {
    
    @Pact(consumer = "query-api")
    public RequestResponsePact eventsQueryContract(PactDslWithProvider builder) {
        return builder
            .given("events exist for tenant-123")
            .uponReceiving("a request for recent events")
            .path("/api/v1/events")
            .method("GET")
            .query("tenant_id=tenant-123&limit=10")
            .willRespondWith()
            .status(200)
            .body(new PactDslJsonArray()
                .object()
                    .uuid("event_id")
                    .stringValue("tenant_id", "tenant-123")
                    .datetime("event_time", "yyyy-MM-dd'T'HH:mm:ss'Z'")
                .closeObject()
            )
            .toPact();
    }
    
    @Test
    @PactTestFor(pactMethod = "eventsQueryContract")
    void testEventsQuery(MockServer mockServer) {
        RestTemplate restTemplate = new RestTemplate();
        ResponseEntity<String> response = restTemplate.getForEntity(
            mockServer.getUrl() + "/api/v1/events?tenant_id=tenant-123&limit=10",
            String.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
```

**Ingestion Gateway → Kafka** (`IngestionKafkaTest.java`):

```java
@ExtendWith(PactConsumerTestExt.class)
public class IngestionKafkaTest {
    
    @Pact(consumer = "ingestion-gateway")
    public MessagePact kafkaPublishContract(MessagePactBuilder builder) {
        return builder
            .expectsToReceive("event published to raw.events topic")
            .withMetadata(Map.of("topic", "raw.events"))
            .withContent(new PactDslJsonBody()
                .uuid("event_id")
                .stringValue("tenant_id", "tenant-123")
            )
            .toPact();
    }
}
```

**Vector Indexer → Milvus** (`VectorIndexerMilvusTest.java`):

```java
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "milvus", port = "19530")
public class VectorIndexerMilvusTest {
    
    @Pact(consumer = "vector-indexer")
    public RequestResponsePact insertEmbeddingContract(PactDslWithProvider builder) {
        return builder
            .given("collection exists")
            .uponReceiving("insert embedding request")
            .path("/v2/vectordb/entities/insert")
            .method("POST")
            .body(/* embedding payload */)
            .willRespondWith()
            .status(200)
            .toPact();
    }
}
```

### Provider Verification Pattern

Location: `pacts/providers/<provider>/src/test/java/com/nexus/pact/`

**ClickHouse Provider** (`ClickHouseProviderTest.java`):

```java
@Provider("clickhouse")
@PactFolder("../../../pacts")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
public class ClickHouseProviderTest {
    
    @Autowired
    private ClickHouseTemplate clickHouseTemplate;
    
    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }
    
    @State("events exist for tenant-123")
    public void eventsExistForTenant() {
        clickHouseTemplate.execute(
            "INSERT INTO nexus.events (event_id, tenant_id, event_time) VALUES " +
            "(generateUUIDv4(), 'tenant-123', now())"
        );
    }
}
```

### Scripts

**`pacts/scripts/run-consumer-tests.sh`:**
```bash
#!/bin/bash
set -e

cd consumers/query-api && mvn clean test
cd ../ingestion-gateway && mvn clean test
cd ../vector-indexer && mvn clean test

# Copy generated pacts
mkdir -p ../../pacts
cp query-api/target/pacts/*.json ../../pacts/
cp ingestion-gateway/target/pacts/*.json ../../pacts/
cp vector-indexer/target/pacts/*.json ../../pacts/

echo "✅ Consumer tests passed, pacts generated"
```

**`pacts/scripts/run-provider-tests.sh`:**
```bash
#!/bin/bash
set -e

cd providers/clickhouse && mvn clean verify
cd ../kafka && mvn clean verify
cd ../milvus && mvn clean verify

echo "✅ Provider verifications passed"
```

---

## Priority 3: API v2 Verification (Day 11)

### Verification Steps

1. **Check existing code:**
```bash
cd services/query-api/src/main/java
find . -name "*V2*Controller.java"
find . -path "*/v2/*" -name "*.java"
```

2. **If v2 exists:**
   - Test endpoints
   - Verify deprecation headers on v1
   - Update documentation

3. **If v2 missing, implement:**

```java
@RestController
@RequestMapping("/api/v2/events")
public class EventsV2Controller {
    
    @GetMapping
    public ResponseEntity<EventsResponseV2> queryEvents(
        @RequestHeader("X-Tenant-ID") String tenantId,
        @RequestParam(required = false) String cursor,
        @RequestParam(defaultValue = "100") int limit
    ) {
        // Cursor-based pagination (v2 improvement over offset pagination)
        Page<Event> events = eventService.findByTenantWithCursor(tenantId, cursor, limit);
        return ResponseEntity.ok(
            new EventsResponseV2(
                events.getContent(),
                events.hasNext() ? events.getNextCursor() : null
            )
        );
    }
}
```

4. **Add deprecation headers to v1:**

```java
@GetMapping("/api/v1/events")
public ResponseEntity<List<Event>> queryEventsV1(/* params */) {
    return ResponseEntity.ok()
        .header("Deprecation", "true")
        .header("Sunset", "2027-07-01T00:00:00Z")
        .header("Link", "</api/v2/events>; rel=\"successor-version\"")
        .body(events);
}
```

---

## Testing Strategy

### Helm Charts

**Syntax validation:**
```bash
helm lint ./charts/nexus-platform
helm template nexus-dev ./charts/nexus-platform --values values-dev.yaml --debug
```

**Dry-run install:**
```bash
helm install nexus-dev ./charts/nexus-platform \
  --namespace nexus-dev --create-namespace \
  --values values-dev.yaml --dry-run --debug
```

**Local K8s test:**
```bash
# Start minikube
minikube start --cpus=4 --memory=8192

# Install dependencies
helm dependency update ./charts/nexus-platform

# Install chart
helm install nexus-dev ./charts/nexus-platform \
  --namespace nexus-dev --create-namespace \
  --values values-dev.yaml --wait --timeout=10m

# Verify
kubectl get pods -n nexus-dev -w
kubectl logs -n nexus-dev -l app.kubernetes.io/component=ingestion-gateway
```

### Pact Contracts

**Run tests:**
```bash
cd pacts
./scripts/run-consumer-tests.sh
./scripts/run-provider-tests.sh
```

**View generated contracts:**
```bash
ls -la pacts/*.json
cat pacts/query-api-clickhouse.json | jq
```

---

## Common Issues & Solutions

### Helm: ImagePullBackOff
**Cause:** Image doesn't exist in registry  
**Solution:** Update `values.yaml` with correct image tags or build images locally

### Helm: PVC Pending
**Cause:** StorageClass doesn't exist  
**Solution:** Install local-path-provisioner or adjust storageClass in values

### Pact: Test Fails
**Cause:** Contract mismatch  
**Solution:** Check provider state handlers match contract `given()` clauses

### Pact: Provider Verification Fails
**Cause:** Real provider returns different data than contract  
**Solution:** Update contract or fix provider implementation

---

## Success Checklist

### Helm Charts
- [ ] All 61 template files created
- [ ] `helm lint` passes with no errors
- [ ] `helm template` renders without errors
- [ ] Successfully deploys to minikube/kind
- [ ] All pods reach Running state (5/5 ready)
- [ ] Ingestion → ClickHouse pipeline works
- [ ] HPA scales pods under load (test with k6)

### Pact Contracts
- [ ] 3 consumer tests pass
- [ ] 3 provider verifications pass
- [ ] Pact JSON files generated in `pacts/` directory
- [ ] Scripts execute successfully
- [ ] CI/CD pipeline integrated (GitHub Actions)

### API v2
- [ ] v2 endpoints exist and return data
- [ ] v1 endpoints return deprecation headers
- [ ] Migration guide tested with real clients
- [ ] Backward compatibility verified

---

## Time Estimates

| Task | Time | Cumulative |
|------|------|------------|
| ClickHouse Writer templates | 2h | 2h |
| Query API templates | 2.5h | 4.5h |
| Flink templates | 4h | 8.5h |
| AI Orchestrator templates | 3h | 11.5h |
| Vector Indexer templates | 1.5h | 13h |
| Other services (4×1.5h) | 6h | 19h |
| Network policies | 1h | 20h |
| Service monitors | 2h | 22h |
| PDBs | 1h | 23h |
| **Helm Total** | **23 hours** | - |
| | | |
| Query API → CH consumer test | 4h | 4h |
| Ingestion → Kafka consumer test | 4h | 8h |
| Vector → Milvus consumer test | 4h | 12h |
| CH provider verification | 2h | 14h |
| Kafka provider verification | 2h | 16h |
| Milvus provider verification | 2h | 18h |
| Scripts + CI integration | 2h | 20h |
| **Pact Total** | **20 hours** | - |
| | | |
| API v2 verification/implementation | 8h | 8h |
| **API v2 Total** | **8 hours** | - |
| | | |
| **GRAND TOTAL** | **51 hours** | ~**6.5 days** |

---

## Final Notes

- **Templates are repetitive** - Use ingestion-gateway as reference, copy-modify for other services
- **Don't overthink** - Follow the pattern, test incrementally
- **Test early and often** - Deploy to minikube after each service
- **Pact is conceptually simple** - Write test, mock provider, verify

**This is the final 9%** - After this, NexusObserver v5.0 is production-ready! 🎉
