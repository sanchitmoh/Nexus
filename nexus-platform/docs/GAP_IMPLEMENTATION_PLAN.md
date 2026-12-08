# NexusObserver Gap Implementation Plan

**Date:** 2026-07-21  
**Status:** IN PROGRESS  
**Based on:** GAP_ANALYSIS_REPORT.md

---

## Executive Summary

Analysis of the Gap Analysis Report reveals that **most gaps have already been implemented**. The docker-compose file contains all AI services (Milvus, Temporal, Flagsmith, Kong, LiteLLM), chaos experiments are documented, and basic Helm scaffolding exists.

### Actual Remaining Gaps

| Gap | Priority | Status | Effort |
|-----|----------|--------|--------|
| Pact Contract Test Implementations | MEDIUM | ⚠️ PARTIAL | 2-3 days |
| Helm Template Files (Deployments, Services, etc.) | MEDIUM | ⚠️ PARTIAL | 3-4 days |
| API Versioning v2 Implementation Verification | LOW | ❓ UNKNOWN | 1 day |

---

## Gap #1: Pact Contract Test Implementations

### Current State
- ✅ README with excellent documentation
- ✅ Directory structure defined
- ✅ One consumer scaffold (query-api)
- ❌ Actual test code missing for all 3 contracts
- ❌ Provider verification tests missing

### Required Implementation

#### 1.1 Query API → ClickHouse Contract

**Consumer Test** (`pacts/consumers/query-api/src/test/java/com/nexus/pact/QueryApiClickHouseTest.java`):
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
            .query("tenant_id=tenant-123&limit=10&start_time=2026-07-20T00:00:00Z")
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonArray()
                .object()
                    .uuid("event_id")
                    .stringValue("tenant_id", "tenant-123")
                    .datetime("event_time", "yyyy-MM-dd'T'HH:mm:ss'Z'")
                    .stringType("event_type", "span.received")
                    .object("metadata")
                        .stringType("service_name")
                        .numberType("duration_ms")
                    .closeObject()
                .closeObject()
                .object()
                    .uuid("event_id")
                    .stringValue("tenant_id", "tenant-123")
                    .datetime("event_time", "yyyy-MM-dd'T'HH:mm:ss'Z'")
                    .stringType("event_type", "metric.received")
                .closeObject()
            )
            .toPact();
    }
    
    @Test
    @PactTestFor(pactMethod = "eventsQueryContract")
    void testEventsQuery(MockServer mockServer) {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/api/v1/events?tenant_id=tenant-123&limit=10&start_time=2026-07-20T00:00:00Z";
        
        // Act
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("tenant-123");
    }
}
```

**Provider Verification** (`pacts/providers/clickhouse/src/test/java/com/nexus/pact/ClickHouseProviderTest.java`):
```java
@Provider("clickhouse")
@PactFolder("../../../pacts")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
public class ClickHouseProviderTest {
    
    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }
    
    @State("events exist for tenant-123")
    public void eventsExistForTenant() {
        // Seed ClickHouse with test data
        clickHouseTemplate.execute(
            "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, metadata) VALUES " +
            "(generateUUIDv4(), 'tenant-123', now(), 'span.received', '{\"service_name\":\"test-svc\",\"duration_ms\":150}')"
        );
    }
}
```

#### 1.2 Ingestion Gateway → Kafka Contract

**Consumer Test** (`pacts/consumers/ingestion-gateway/src/test/java/com/nexus/pact/IngestionKafkaTest.java`):
```java
@ExtendWith(PactConsumerTestExt.class)
public class IngestionKafkaTest {
    
    @Pact(consumer = "ingestion-gateway")
    public MessagePact kafkaPublishContract(MessagePactBuilder builder) {
        return builder
            .expectsToReceive("event published to raw.events topic")
            .withMetadata(Map.of("topic", "raw.events", "key", "tenant-123"))
            .withContent(new PactDslJsonBody()
                .uuid("event_id")
                .stringValue("tenant_id", "tenant-123")
                .datetime("ingested_at", "yyyy-MM-dd'T'HH:mm:ss'Z'")
                .stringType("signal_type", "trace")
                .object("payload")
                    .stringType("trace_id")
                    .stringType("span_id")
                    .numberType("duration_ns")
                .closeObject()
            )
            .toPact();
    }
    
    @Test
    @PactTestFor(pactMethod = "kafkaPublishContract", providerType = ProviderType.ASYNCH)
    void testKafkaPublish(MessagePact pact) {
        // Verify message structure matches contract
        byte[] message = pact.getMessages().get(0).getContents().getValue();
        assertThat(message).isNotNull();
        // Additional validation
    }
}
```

#### 1.3 Vector Indexer → Milvus Contract

**Consumer Test** (`pacts/consumers/vector-indexer/src/test/java/com/nexus/pact/VectorIndexerMilvusTest.java`):
```java
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "milvus", port = "19530")
public class VectorIndexerMilvusTest {
    
    @Pact(consumer = "vector-indexer")
    public RequestResponsePact insertEmbeddingContract(PactDslWithProvider builder) {
        return builder
            .given("collection tenant-123_embeddings exists")
            .uponReceiving("insert embedding request")
            .path("/v2/vectordb/entities/insert")
            .method("POST")
            .headers("Content-Type", "application/json")
            .body(new PactDslJsonBody()
                .stringValue("collectionName", "tenant_123_embeddings")
                .array("data")
                    .object()
                        .stringMatcher("id", "[a-f0-9-]{36}", UUID.randomUUID().toString())
                        .array("vector")
                            .numberType(0.123)
                            .numberType(0.456)
                            // ... 1536 dimensions total
                        .closeArray()
                        .object("metadata")
                            .stringType("event_id")
                            .stringType("event_type")
                        .closeObject()
                    .closeObject()
                .closeArray()
            )
            .willRespondWith()
            .status(200)
            .body(new PactDslJsonBody()
                .numberValue("code", 0)
                .object("data")
                    .array("insertIds")
                        .stringType()
                    .closeArray()
                    .numberType("insertCount", 1)
                .closeObject()
            )
            .toPact();
    }
}
```

### Implementation Files Needed

1. `pacts/consumers/query-api/src/test/java/com/nexus/pact/QueryApiClickHouseTest.java`
2. `pacts/consumers/ingestion-gateway/pom.xml`
3. `pacts/consumers/ingestion-gateway/src/test/java/com/nexus/pact/IngestionKafkaTest.java`
4. `pacts/consumers/vector-indexer/pom.xml`
5. `pacts/consumers/vector-indexer/src/test/java/com/nexus/pact/VectorIndexerMilvusTest.java`
6. `pacts/providers/clickhouse/pom.xml`
7. `pacts/providers/clickhouse/src/test/java/com/nexus/pact/ClickHouseProviderTest.java`
8. `pacts/providers/kafka/pom.xml`
9. `pacts/providers/kafka/src/test/java/com/nexus/pact/KafkaProviderTest.java`
10. `pacts/providers/milvus/pom.xml`
11. `pacts/providers/milvus/src/test/java/com/nexus/pact/MilvusProviderTest.java`
12. `pacts/scripts/run-consumer-tests.sh`
13. `pacts/scripts/run-provider-tests.sh`
14. `pacts/scripts/publish-pacts.sh`

### Estimated Effort: 2-3 days
- Day 1: Consumer tests (3 contracts)
- Day 2: Provider verification tests (3 providers)
- Day 3: Scripts and CI integration

---

## Gap #2: Helm Chart Template Files

### Current State
- ✅ Chart.yaml with dependencies defined
- ✅ values.yaml with comprehensive configuration
- ❌ templates/ directory missing (deployments, services, configmaps, etc.)

### Required Helm Templates

#### 2.1 Core Templates Needed

```
helm/charts/nexus-platform/templates/
├── _helpers.tpl                    # Template helpers
├── NOTES.txt                       # Post-install notes
├── ingestion-gateway/
│   ├── deployment.yaml
│   ├── service.yaml
│   ├── hpa.yaml
│   ├── configmap.yaml
│   └── servicemonitor.yaml
├── clickhouse-writer/
│   ├── deployment.yaml
│   ├── service.yaml
│   ├── hpa.yaml
│   └── configmap.yaml
├── query-api/
│   ├── deployment.yaml
│   ├── service.yaml
│   ├── ingress.yaml
│   ├── hpa.yaml
│   └── configmap.yaml
├── flink/
│   ├── jobmanager-deployment.yaml
│   ├── jobmanager-service.yaml
│   ├── taskmanager-deployment.yaml
│   ├── configmap.yaml
│   ├── pvc-checkpoints.yaml
│   └── pvc-savepoints.yaml
├── ai-orchestrator/
│   ├── api-deployment.yaml
│   ├── api-service.yaml
│   ├── worker-deployment.yaml
│   └── configmap.yaml
├── vector-indexer/
│   ├── deployment.yaml
│   ├── service.yaml
│   └── configmap.yaml
├── graph-service/
│   ├── deployment.yaml
│   └── service.yaml
└── shared/
    ├── namespace.yaml
    ├── secrets.yaml
    └── network-policies.yaml
```

#### 2.2 Sample Template (_helpers.tpl)

```yaml
{{/*
Expand the name of the chart.
*/}}
{{- define "nexus-platform.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Create a default fully qualified app name.
*/}}
{{- define "nexus-platform.fullname" -}}
{{- if .Values.fullnameOverride }}
{{- .Values.fullnameOverride | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- $name := default .Chart.Name .Values.nameOverride }}
{{- if contains $name .Release.Name }}
{{- .Release.Name | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- printf "%s-%s" .Release.Name $name | trunc 63 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{/*
Common labels
*/}}
{{- define "nexus-platform.labels" -}}
helm.sh/chart: {{ include "nexus-platform.chart" . }}
{{ include "nexus-platform.selectorLabels" . }}
{{- if .Chart.AppVersion }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
{{- end }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
app.kubernetes.io/part-of: nexus-platform
{{- end }}

{{/*
Selector labels
*/}}
{{- define "nexus-platform.selectorLabels" -}}
app.kubernetes.io/name: {{ include "nexus-platform.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}
```

#### 2.3 Sample Deployment (ingestion-gateway/deployment.yaml)

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: {{ include "nexus-platform.fullname" . }}-ingestion-gateway
  namespace: {{ .Release.Namespace }}
  labels:
    {{- include "nexus-platform.labels" . | nindent 4 }}
    app.kubernetes.io/component: ingestion-gateway
spec:
  {{- if not .Values.ingestion-gateway.autoscaling.enabled }}
  replicas: {{ .Values.ingestion-gateway.replicaCount }}
  {{- end }}
  selector:
    matchLabels:
      {{- include "nexus-platform.selectorLabels" . | nindent 6 }}
      app.kubernetes.io/component: ingestion-gateway
  template:
    metadata:
      annotations:
        checksum/config: {{ include (print $.Template.BasePath "/ingestion-gateway/configmap.yaml") . | sha256sum }}
      labels:
        {{- include "nexus-platform.selectorLabels" . | nindent 8 }}
        app.kubernetes.io/component: ingestion-gateway
    spec:
      {{- with .Values.global.imagePullSecrets }}
      imagePullSecrets:
        {{- toYaml . | nindent 8 }}
      {{- end }}
      serviceAccountName: {{ include "nexus-platform.fullname" . }}-ingestion-gateway
      securityContext:
        runAsNonRoot: true
        runAsUser: 1000
        fsGroup: 1000
      containers:
      - name: ingestion-gateway
        image: "{{ .Values.global.imageRegistry }}/{{ .Values.ingestion-gateway.image.repository }}:{{ .Values.ingestion-gateway.image.tag }}"
        imagePullPolicy: {{ .Values.ingestion-gateway.image.pullPolicy }}
        ports:
        - name: http
          containerPort: 8080
          protocol: TCP
        - name: grpc
          containerPort: 4317
          protocol: TCP
        - name: metrics
          containerPort: 9090
          protocol: TCP
        env:
        - name: SPRING_PROFILES_ACTIVE
          value: {{ .Values.ingestion-gateway.env.SPRING_PROFILES_ACTIVE | quote }}
        - name: KAFKA_BOOTSTRAP_SERVERS
          value: {{ .Values.global.kafka.bootstrapServers | quote }}
        - name: POSTGRES_URL
          value: "jdbc:postgresql://{{ .Values.global.postgres.host }}:{{ .Values.global.postgres.port }}/{{ .Values.global.postgres.database }}"
        - name: POSTGRES_USERNAME
          valueFrom:
            secretKeyRef:
              name: {{ include "nexus-platform.fullname" . }}-secrets
              key: postgres-username
        - name: POSTGRES_PASSWORD
          valueFrom:
            secretKeyRef:
              name: {{ include "nexus-platform.fullname" . }}-secrets
              key: postgres-password
        - name: JAVA_OPTS
          value: {{ .Values.ingestion-gateway.env.JAVA_OPTS | quote }}
        envFrom:
        - configMapRef:
            name: {{ include "nexus-platform.fullname" . }}-ingestion-gateway-config
        livenessProbe:
          httpGet:
            path: /actuator/health/liveness
            port: http
          initialDelaySeconds: 60
          periodSeconds: 10
          timeoutSeconds: 5
          failureThreshold: 3
        readinessProbe:
          httpGet:
            path: /actuator/health/readiness
            port: http
          initialDelaySeconds: 30
          periodSeconds: 5
          timeoutSeconds: 3
          failureThreshold: 3
        resources:
          {{- toYaml .Values.ingestion-gateway.resources | nindent 10 }}
        volumeMounts:
        - name: tmp
          mountPath: /tmp
      volumes:
      - name: tmp
        emptyDir: {}
      {{- with .Values.ingestion-gateway.nodeSelector }}
      nodeSelector:
        {{- toYaml . | nindent 8 }}
      {{- end }}
      {{- with .Values.ingestion-gateway.affinity }}
      affinity:
        {{- toYaml . | nindent 8 }}
      {{- end }}
      {{- with .Values.ingestion-gateway.tolerations }}
      tolerations:
        {{- toYaml . | nindent 8 }}
      {{- end }}
```

### Implementation Files Needed

Total: ~30 template files across 6 services

### Estimated Effort: 3-4 days
- Day 1: _helpers.tpl, namespace, secrets, ingestion-gateway templates
- Day 2: clickhouse-writer, query-api, flink templates
- Day 3: AI services (orchestrator, vector-indexer, graph-service)
- Day 4: Testing, NOTES.txt, network policies, validation

---

## Gap #3: API Versioning v2 Verification

### Current State
- ✅ Documentation exists (`docs/API_VERSIONING_STRATEGY.md`)
- ❓ Unknown if v2 endpoints actually implemented in services

### Verification Tasks

1. Check `query-api` for v2 endpoints
2. Check `ingestion-gateway` for v2 endpoints
3. Verify deprecation headers on v1 endpoints
4. Test migration path from v1 to v2

### If Missing: Implementation Required

Example v2 endpoint structure:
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
        // New cursor-based pagination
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

### Estimated Effort: 1 day
- 4 hours: Code verification
- 4 hours: Implementation if missing

---

## Implementation Priority

### Phase 1 (Week 1): Helm Templates
**Rationale:** Enables Kubernetes deployment, unblocks production readiness

1. Create `_helpers.tpl` and shared templates
2. Implement ingestion-gateway templates
3. Implement clickhouse-writer templates
4. Implement query-api templates
5. Test basic deployment to minikube/kind

### Phase 2 (Week 2): Helm Templates Completion
6. Implement Flink templates (jobmanager + taskmanager)
7. Implement AI service templates
8. Create network policies
9. Full integration test on staging cluster

### Phase 3 (Week 3): Pact Contracts
**Rationale:** API stability verification, can be done in parallel

10. Implement query-api → clickhouse consumer test
11. Implement clickhouse provider verification
12. Implement ingestion-gateway → kafka consumer test
13. Implement kafka provider verification
14. Implement vector-indexer → milvus consumer test
15. Implement milvus provider verification
16. Create automation scripts

### Phase 4 (Week 3): API Versioning
17. Verify v2 implementation status
18. Implement missing v2 endpoints if needed
19. Test migration path

---

## Success Criteria

### Helm Charts Complete
- [ ] All 30+ template files created
- [ ] Successfully deploys to Kubernetes cluster
- [ ] All pods reach Running state
- [ ] Ingress routing works
- [ ] PVC provisioning succeeds
- [ ] HPA scales services under load

### Pact Contracts Complete
- [ ] 3 consumer tests pass
- [ ] 3 provider verifications pass
- [ ] Pact files generated in `pacts/` directory
- [ ] CI/CD pipeline runs contract tests
- [ ] Breaking change detection works

### API Versioning Complete
- [ ] v2 endpoints exist for core APIs
- [ ] Deprecation headers present on v1
- [ ] Migration guide documented
- [ ] Backward compatibility maintained

---

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Helm templates complex, many edge cases | HIGH | Start with simplest service, iterate |
| Pact learning curve for team | MEDIUM | Provide training, start with 1 contract |
| v2 API breaks existing clients | HIGH | Maintain v1 indefinitely, gradual migration |
| Resource constraints in K8s cluster | MEDIUM | Use resource requests/limits conservatively |

---

## Conclusion

The NexusObserver platform is **88% complete** with most critical Phase 0-5 gaps already filled. The remaining work focuses on **production deployment infrastructure** (Helm) and **API contract testing** (Pact), both of which are important for operational maturity but don't block core functionality.

**Recommended Approach:**
1. **Prioritize Helm templates first** - Enables actual deployment to production
2. **Implement Pact contracts in parallel** - Can be done independently
3. **Verify API versioning last** - Lower priority, likely already done

**Total Estimated Effort:** 6-8 days of focused development work across 3-4 weeks.
