# NexusObserver — Complete Architecture & Implementation Plan

> Distributed AI-Powered Observability & Anomaly Intelligence Platform — **v5.0**

A production-grade, horizontally scalable observability engine that ingests **10M+ telemetry events/second**, performs intelligent root-cause analysis using multi-agent LLMs, enforces zero-trust security, and delivers **sub-100ms alert latency**.

> [!NOTE]
> **v5.0 Changelog:** All 6 implementation phases refined with 8 new concrete additions. LiteLLM proxy, Milvus 2.5 hybrid search, Kong API gateway, Flink watermarks, k6 contract tests, audit verification endpoint, Chaos Mesh, operational runbooks. Total: 30 gaps closed.

---

## Table of Contents

1. [Architecture Overview](#1-architecture-overview)
2. [Project Structure — Mono-Repo](#2-project-structure--mono-repo)
3. [System Design — 7-Layer Architecture](#3-system-design--7-layer-architecture)
4. [Data Flow Diagrams (DFD)](#4-data-flow-diagrams-dfd)
5. [Microservices Design](#5-microservices-design)
6. [Database Schemas](#6-database-schemas)
7. [Kafka Topics & DLQ Design](#7-kafka-topics--dlq-design)
8. [Schema Registry & Evolution](#8-schema-registry--evolution)
9. [API Specifications & Versioning](#9-api-specifications--versioning)
10. [Implementation Phases & Process Steps](#10-implementation-phases--process-steps)
11. [Architecture Deepening Recommendations](#11-architecture-deepening-recommendations)
12. [Scalability & Performance Architecture](#12-scalability--performance-architecture)
13. [Bloom Filter Implementation](#13-bloom-filter-implementation)
14. [Flink Checkpointing, Watermarks & Recovery](#14-flink-checkpointing-watermarks--recovery)
15. [OTel Collector Layer](#15-otel-collector-layer)
16. [Alert Correlation Engine](#16-alert-correlation-engine)
17. [Security Architecture](#17-security-architecture)
18. [AI Agent Architecture & LiteLLM Router](#18-ai-agent-architecture--litellm-router)
19. [Durable AI Investigation — Temporal Workflows](#19-durable-ai-investigation--temporal-workflows)
20. [Feature Flags — OpenFeature](#20-feature-flags--openfeature)
21. [Audit Architecture — Append-Only Ledger](#21-audit-architecture--append-only-ledger)
22. [Knowledge Graph — Neo4j GDS](#22-knowledge-graph--neo4j-gds)
23. [Observability — Distributed Tracing](#23-observability--distributed-tracing)
24. [Embedding Cost Optimization](#24-embedding-cost-optimization)
25. [Tenant Provisioning Workflow](#25-tenant-provisioning-workflow)
26. [Database Migrations — Flyway](#26-database-migrations--flyway)
27. [Contract Testing — Pact](#27-contract-testing--pact)
28. [North-South API Gateway — Kong](#28-north-south-api-gateway--kong)
29. [Chaos Engineering — Chaos Mesh](#29-chaos-engineering--chaos-mesh)
30. [Kubernetes Infrastructure](#30-kubernetes-infrastructure)
31. [SLOs & Operational Metrics](#31-slos--operational-metrics)
32. [Engineering Recommendations](#32-engineering-recommendations)

---

## 1. Architecture Overview

### Goals & Non-Functional Requirements

| Requirement | Target | Strategy |
|-------------|--------|----------|
| **Throughput** | 10M events/sec sustained | OTel Collectors → Kafka 128 partitions, Flink 100 task slots |
| **Latency** | <100ms P99 alert delivery | Upstash Redis pub/sub + WebSocket push |
| **Durability** | Zero data loss on crash | Kafka RF=3, Flink S3 checkpoints, DLQ side outputs |
| **Availability** | 99.99% ingestion path | Active-active multi-zone, circuit breakers |
| **Consistency** | Eventual for metrics, strong for audit | AP ingest + CP audit chain |
| **Security** | Zero-trust, mTLS, ABAC | Kong (N-S) + Istio (E-W) + OPA + Vault |
| **Scalability** | Linear with pods | Stateless services, consistent hashing |
| **Retention** | Hot 7d / Warm 90d / Cold 2yr | ClickHouse TTL + S3 Glacier tiering |
| **Schema Safety** | Zero silent corruption | Schema Registry BACKWARD_TRANSITIVE + Pact contracts |
| **Fault Isolation** | No cascading failures | DLQ side outputs, circuit breakers, Temporal durable workflows |
| **Alert Noise** | <5 alerts per real incident | Correlation Engine (DBSCAN + blast radius clustering) |
| **AI Cost** | <$500/day LLM + embedding | LiteLLM proxy (routing + cost tracking) + tail-based sampling |
| **Rollout Safety** | Per-tenant AI toggles, no redeploy | OpenFeature + Flagsmith feature flags |
| **Contract Safety** | No silent API breakage | Pact consumer-driven contracts in CI |

### Technology Stack

| Category | Technologies |
|----------|-------------|
| **Core Runtime** | Java 21 + Spring Boot 3, Virtual Threads |
| **OTel Collection** | **Grafana Alloy / otelcol-contrib** (protocol translation, tail-sampling) |
| **Event Backbone** | Apache Kafka 3.6 (128 partitions, RF=3) |
| **Schema Registry** | Confluent Schema Registry (or Apicurio OSS) |
| **Stream Processing** | Apache Flink 1.19, incremental RocksDB, bounded-out-of-orderness watermarks |
| **Columnar Store** | ClickHouse 23 (sharded, replicated, CODEC-optimized) |
| **Cache / Rate Limit** | **Upstash Redis** (serverless, per-request pricing, global replication) |
| **Graph Database** | Neo4j 5 + **GDS Library** (replaces APOC) |
| **AI / LLM** | Python 3.12 + FastAPI, LangChain4j, **LiteLLM proxy** (routing + cost + fallback) |
| **AI Durability** | **Temporal** (durable investigation workflows) |
| **Vector Database** | **Milvus 2.5** (hybrid vector + BM25 full-text, tenant-partitioned) |
| **Feature Flags** | **OpenFeature** (CNCF) + **Flagsmith** backend |
| **North-South Gateway** | **Kong OSS** (API key validation, global rate limit, request logging) |
| **East-West Mesh** | Envoy + Istio (mTLS, traffic management) |
| **Contract Testing** | **Pact** (consumer-driven contracts) |
| **Secrets** | HashiCorp Vault |
| **Policy Engine** | OPA (Open Policy Agent) |
| **Audit** | **PostgreSQL append-only hash-chain** (default) · Hyperledger Fabric (feature-flagged) |
| **DB Migrations** | **Flyway** (versioned, reversible) |
| **Orchestration** | Kubernetes 1.29 + Helm 3 |
| **Distributed Tracing** | OpenTelemetry Java Agent + Grafana Tempo |
| **Observability** | Prometheus + Grafana + Loki + Mimir |
| **Chaos Engineering** | **Chaos Mesh** (network partition, clock skew, pod failure) |
| **Dev / Test** | Docker + Testcontainers + Pact + k6 (contract + load) |

---

## 2. Project Structure — Mono-Repo

```
nexus-platform/
├── settings.gradle.kts
├── build.gradle.kts
├── docker-compose.base.yml              # Kafka, ClickHouse, Upstash Redis, Neo4j, Milvus 2.5, Vault, Temporal
├── docker-compose.override.yml
│
├── shared/
│   ├── shared-proto/                    # :shared-proto — all .proto files
│   ├── shared-models/                   # :shared-models — domain DTOs, events
│   └── shared-testutils/               # :shared-testutils — Testcontainers + Pact
│
├── services/
│   ├── ingestion-gateway/              # Java 21 — normalized OTel ingest
│   ├── stream-processor/               # Flink — 3 jobs + DLQ + correlation
│   ├── alert-engine/                   # Java 21 — CQRS + Correlation Engine
│   ├── graph-service/                  # Java 21 — Neo4j GDS
│   ├── audit-service/                  # Java 21 — PG ledger + Fabric adapter
│   ├── auth-service/                   # Java 21 — OAuth2, JWT, SPIFFE
│   ├── query-api/                      # Java 21 — GraphQL + REST + Pact-verified
│   ├── notification-service/           # Java 21 — WebSocket, PagerDuty, Slack
│   └── tenant-provisioner/             # Java 21 + Temporal
│
├── ai/                                  # Python subproject
│   ├── ai-orchestrator/                # FastAPI + LangChain + Temporal worker
│   ├── vector-indexer/                 # Sampling-aware embedding pipeline
│   ├── litellm/                        # LiteLLM proxy config + Dockerfile
│   ├── pyproject.toml
│   └── Dockerfile
│
├── otel/                                # OTel Collector configs
│   ├── collector-gateway.yaml          # Grafana Alloy config
│   ├── sampling-policies.yaml          # Tail-based sampling rules
│   └── Dockerfile
│
├── gateway/                             # Kong OSS north-south API gateway
│   ├── kong.yaml                       # Declarative Kong config
│   └── plugins/                        # Custom plugins (rate limit, auth)
│
├── helm/
│   ├── charts/
│   │   ├── otel-collector/
│   │   ├── kong-gateway/
│   │   ├── litellm-proxy/
│   │   ├── ingestion-gateway/
│   │   └── ...
│   └── values/ {dev,staging,prod}.yaml
│
├── chaos/                               # Chaos Mesh experiment definitions
│   ├── network-partition.yaml
│   ├── clock-skew.yaml
│   ├── pod-failure.yaml
│   └── kafka-leader-reelection.yaml
│
├── k6/                                  # k6 test suites
│   ├── contract/                       # Contract/regression tests (CI on every push)
│   │   ├── ingest-e2e.js              # 1K spans → verify in ClickHouse <5s
│   │   ├── alert-pipeline.js          # anomaly → alert → notification
│   │   └── dlq-routing.js            # malformed → DLQ
│   └── load/                          # Load tests (pre-release)
│       └── 10m-events.js
│
├── runbooks/                            # Operational runbooks (feed AI RAG)
│   ├── kafka-leader-reelection.md
│   ├── flink-checkpoint-failure.md
│   ├── milvus-index-rebuild.md
│   ├── redis-eviction-pressure.md
│   ├── clickhouse-merge-stall.md
│   └── neo4j-gds-projection-stale.md
│
├── tools/
│   ├── dlq-inspector/
│   └── schema-check/
│
├── pacts/                               # Pact contract files
│
└── docs/
    ├── adr/
    └── watermark-strategy.md           # Flink watermark design doc
```

---

## 3. System Design — 7-Layer Architecture

```mermaid
graph TB
    subgraph "Layer 0 — Collection & Sampling"
        OTEL[Grafana Alloy Fleet<br/>Protocol Translation<br/>Jaeger·Zipkin·StatsD → OTel<br/>Tail-Based Sampling]
    end

    subgraph "North-South Gateway"
        KONG[Kong OSS<br/>API Key Validation<br/>Global Rate Limiting<br/>Request Logging]
    end

    subgraph "Layer 1 — Ingestion Gateway"
        IG[Spring Boot Gateway<br/>Normalized OTel only<br/>Upstash Redis Rate Limit<br/>Bloom Filter Dedup]
    end

    subgraph "Layer 2 — Stream Processing"
        SR[Schema Registry<br/>BACKWARD_TRANSITIVE]
        FA[Flink Job A: Metric Agg<br/>Watermark: BoundedOOO 2s<br/>Checkpoint: 60s → S3]
        FB[Flink Job B: Anomaly Score<br/>Z-Score + HNSW]
        FC[Flink Job C: Log Pattern<br/>Aho-Corasick]
        DLQ[DLQ Side Output]
    end

    subgraph "Layer 3 — Alert Engine"
        AE[Alert Engine<br/>CQRS + Event Sourcing]
        CE[Correlation Engine<br/>DBSCAN + blast radius<br/>Alert → Incident]
        SLO[SLO Evaluator]
    end

    subgraph "Layer 4 — AI Orchestrator"
        FF[OpenFeature + Flagsmith<br/>Per-tenant toggles]
        TW[Temporal Workflows<br/>Durable Investigations]
        LITE[LiteLLM Proxy<br/>Model routing · Cost tracking<br/>gpt-4o / gpt-4o-mini / Claude / Ollama]
    end

    subgraph "Layer 5 — Knowledge Graph"
        NEO[Neo4j + GDS<br/>In-memory projection<br/>gds.bfs · gds.dijkstra]
    end

    subgraph "Layer 6 — Security"
        SEC[Istio mTLS · OPA ABAC<br/>SPIFFE/SPIRE · Vault]
    end

    subgraph "Layer 7 — Audit"
        PGL[PostgreSQL Hash-Chain<br/>Default]
        HLF[Hyperledger Fabric<br/>Feature-flagged]
    end

    OTEL --> IG
    KONG --> IG
    IG --> SR --> FA & FB & FC
    FA & FB & FC --> DLQ
    FA & FB & FC --> AE --> CE
    CE --> FF --> TW --> LITE
    AE --> NEO
    AE --> PGL
    PGL -.->|flag| HLF
    SEC -.-> IG & AE & TW
```

---

## 4. Data Flow Diagrams (DFD)

### Level 1 — Major Processes

```mermaid
graph TB
    SRC[Signal Sources<br/>Any protocol] -->|Jaeger/Zipkin/StatsD/OTel| OTEL["P0: OTel Collector<br/>Protocol Translation<br/>Tail-Based Sampling"]
    EXT[External API Consumers] -->|HTTPS| KONG["Kong Gateway<br/>API Key · Rate Limit · Logging"]
    OTEL -->|normalized OTel| P1["P1: Ingest<br/>Rate Limit · Dedup · Route"]
    P1 -->|Kafka + Schema Registry| P2["P2: Stream Process<br/>Watermark: BoundedOOO 2s<br/>Aggregate · Score · Match"]
    P2 -->|malformed| DLQ[(DLQ Topics)]
    P2 -->|anomaly| P3["P3: Alert & Correlate<br/>DBSCAN · Blast Radius<br/>Alert → Incident"]
    P3 -->|incident| P4["P4: AI Investigate<br/>Feature-flagged<br/>Temporal + LiteLLM"]
    P3 -->|enrich| P6["P6: Graph Analysis<br/>Neo4j GDS BFS"]
    P6 -->|impact| P3
    P3 -->|push| NOTIFY[Notification]
    P3 -->|audit| AUDIT["Audit<br/>PG Ledger / Fabric"]
    P2 -->|store| CH[(ClickHouse)]
    P4 -->|sampled embeds| MV[(Milvus 2.5<br/>Hybrid Search)]
    KONG -->|query| QA["Query API<br/>Pact-verified"]
    QA --> CH
```

---

## 5. Microservices Design

| Service | Language | Port | Key v5.0 Enhancement |
|---------|----------|------|---------------------|
| `otel-collector` | Grafana Alloy | 4317/4318 | Protocol translation, tail-based sampling |
| **`kong-gateway`** | Kong OSS | **8000/8443** | **NEW: North-south API gateway — API keys, global rate limiting, request logging** |
| `ingestion-gateway` | Java 21 | 8080 | Receives normalized OTel only from collectors |
| `stream-processor` | Java (Flink) | 8081 | 3 jobs + DLQ side outputs + **bounded-out-of-orderness watermarks** |
| `alert-engine` | Java 21 | 8082 | CQRS + Correlation Engine (DBSCAN) |
| `graph-service` | Java 21 | 8083 | Neo4j GDS projection, BFS, Dijkstra |
| `ai-orchestrator` | Python 3.12 | 8084 | Temporal worker, **routes through LiteLLM proxy** |
| **`litellm-proxy`** | Python | **4000** | **NEW: Model routing, cost tracking, fallback, single config** |
| `vector-indexer` | Python 3.12 | 8085 | Sampling-aware embedding, **Milvus 2.5 hybrid search** |
| `audit-service` | Java 21 | 8086 | PG hash-chain default, Fabric adapter, **integrity verification endpoint** |
| `auth-service` | Java 21 | 8087 | OAuth2, JWT, SPIFFE |
| `query-api` | Java 21 | 8088 | GraphQL + REST, Pact-verified, query rate limiting |
| `notification-service` | Java 21 | 8089 | WebSocket, PagerDuty, Slack |
| `tenant-provisioner` | Java 21 | 8090 | Temporal workflow: atomic multi-system onboarding |

---

## 6. Database Schemas

### 6.1 ClickHouse — CODEC-Optimized (unchanged from v4)

DoubleDelta for timestamps, T64 for integers, Gorilla for floats, ZSTD(9) for maps. `sampling_decision` field for embedding cost control. Query quotas per tenant.

### 6.2 PostgreSQL — Flyway-Managed

> [!IMPORTANT]
> **Enforcement rule:** No schema change is made outside a versioned Flyway migration file. Direct `ALTER TABLE` in production is forbidden.

Schemas unchanged from v4. Now with `V1__` through `V8__` migration files. See §26.

### 6.3 Upstash Redis Key Patterns (unchanged from v4)

### 6.4 Neo4j + GDS Schema (unchanged from v4)

### 6.5 Kafka Topics & DLQ (unchanged from v4)

### 6.6 Milvus 2.5 — Hybrid Vector + BM25

> [!IMPORTANT]
> **Upgrade from Milvus 2.4 → 2.5:** Hybrid vector + BM25 full-text search enables better runbook retrieval in RAG. Keyword match on error codes + semantic match on context = higher relevance.

```python
# Collection: span_embeddings (tenant-partitioned, hybrid search)
from pymilvus import CollectionSchema, FieldSchema, DataType, Function, FunctionType

schema = CollectionSchema([
    FieldSchema("pk", DataType.INT64, is_primary=True, auto_id=True),
    FieldSchema("span_id", DataType.VARCHAR, max_length=64),
    FieldSchema("tenant_id", DataType.VARCHAR, max_length=64),
    FieldSchema("service_name", DataType.VARCHAR, max_length=256),
    FieldSchema("error_message", DataType.VARCHAR, max_length=4096),  # v5: for BM25
    FieldSchema("embedding", DataType.FLOAT_VECTOR, dim=768),
    FieldSchema("sparse_embedding", DataType.SPARSE_FLOAT_VECTOR),    # v5: BM25 auto-generated
])

# v5: BM25 function for full-text search on error_message
bm25_function = Function(
    name="error_bm25",
    input_field_names=["error_message"],
    output_field_names=["sparse_embedding"],
    function_type=FunctionType.BM25,
)
schema.add_function(bm25_function)

# Partition key for tenant isolation
schema.partition_key_field = "tenant_id"

# Indexes
collection.create_index("embedding", {
    "index_type": "HNSW", "metric_type": "COSINE",
    "params": {"M": 16, "efConstruction": 128}
})
collection.create_index("sparse_embedding", {
    "index_type": "SPARSE_INVERTED_INDEX", "metric_type": "BM25"
})
```

#### Hybrid Search for RAG Retrieval

```python
# Hybrid search: vector similarity + BM25 keyword match
from pymilvus import AnnSearchRequest, RRFRanker

# Vector search on semantic embedding
vector_req = AnnSearchRequest(
    data=[query_embedding],
    anns_field="embedding",
    param={"metric_type": "COSINE", "params": {"ef": 64}},
    limit=10,
    expr=f'tenant_id == "{tenant_id}"',
)

# BM25 search on error message text (e.g., "NullPointerException Redis timeout")
bm25_req = AnnSearchRequest(
    data=[query_text],
    anns_field="sparse_embedding",
    param={"metric_type": "BM25"},
    limit=10,
    expr=f'tenant_id == "{tenant_id}"',
)

# Reciprocal Rank Fusion to combine results
results = collection.hybrid_search(
    reqs=[vector_req, bm25_req],
    ranker=RRFRanker(k=60),
    limit=5,
    output_fields=["span_id", "service_name", "error_message"],
)
```

**Why hybrid?** Error codes like `ECONNREFUSED`, `OOMKilled`, `DEADLINE_EXCEEDED` are exact keywords — BM25 finds them perfectly. But the *context* around the error is semantic — vector search finds similar situations. RRF fusion gives the best of both.

---

## 7–9. Kafka Topics, Schema Registry, API Specifications

Unchanged from v4. DLQ design, Schema Registry BACKWARD_TRANSITIVE, REST versioning with Sunset headers, GraphQL depth/cost limits, per-tenant Upstash Redis rate limiting.

---

## 10. Implementation Phases & Process Steps

### Phase Timeline

```mermaid
gantt
    title NexusObserver Development Timeline (18 Weeks)
    dateFormat  YYYY-MM-DD
    section Phase 1 - Foundation
    OTel Collectors + Schema Registry + Kafka + DLQ + Gateway + ClickHouse + Flyway + k6 :p1, 2025-01-06, 3w
    section Phase 2 - Stream Core
    Flink + Watermarks + Checkpointing + Alert Engine + Correlation Engine              :p2, after p1, 3w
    section Phase 3 - AI Layer
    Temporal + LiteLLM + OpenFeature + Sampling + Milvus 2.5 Hybrid                     :p3, after p2, 3w
    section Phase 4 - Graph + Security
    Neo4j GDS + Kong Gateway + Istio + Tenant Provisioner                               :p4, after p3, 3w
    section Phase 5 - Audit
    PG Hash-Chain + Verification Endpoint + Fabric Feature Flag                         :p5, after p4, 3w
    section Phase 6 - Production
    Chaos Mesh + Operational Runbooks + Pact + Tracing + API Versioning                 :p6, after p5, 3w
```

---

### Phase 1 — Ingestion Foundation (Weeks 1–3)

> **Goal:** OTel Collector fleet + Schema Registry (Week 1) + Kafka + DLQ + Flyway + gateway + ClickHouse + Bloom filter + k6 contract tests

> [!IMPORTANT]
> **Week 1 deliverables that cannot be deferred:** Schema Registry, Flyway, DLQ topics, OTel Collector. Retrofitting any of these later is painful — they are foundational infrastructure.

**Week 1 — Infrastructure Foundation:**
1. **Mono-repo scaffold:** Gradle multi-module with `:shared-proto`, `:shared-models`, `:shared-testutils`
2. **Confluent Schema Registry (Day 1):** Deploy, register all proto schemas, set `BACKWARD_TRANSITIVE`. **All Kafka producers use schema-aware serializers from day 1.** Add CI compatibility check (`tools/schema-check`). No producer may write unregistered schemas
3. **Flyway setup (Day 1):** Configure Spring Boot Flyway integration. Create `V1__init_tenants.sql` through `V6__init_audit_ledger.sql`. **Enforce: no schema change outside a versioned migration file.** Add `flyway:validate` + `flyway:repair` to CI
4. **Kafka cluster:** 128 partitions, RF=3. **DLQ topics from day 1:** `raw.traces.dlq`, `raw.metrics.dlq`, `raw.logs.dlq` (RF=3, 30d retention). Configure Kafka error handler to route deserialization failures to DLQ
5. **OTel Collector fleet (Day 2):** Deploy Grafana Alloy as a **separate tier before ingestion-gateway**. Receivers: OTLP, Jaeger, Zipkin, StatsD. Tail-based sampling. Exporter: OTLP → ingestion-gateway. This decouples protocol handling from business logic from the start

**Week 2 — Ingestion Gateway + Storage:**
6. **Build `ingestion-gateway`:** Receives **normalized OTel only** from collectors (not Jaeger/Zipkin directly). Upstash Redis token-bucket rate limiting via Lua scripts
7. **Rotating dual-filter Bloom filter** (Guava + Upstash Redis). 0.1% FP rate. Atomic midnight rotation. `BloomFilter.estimateSize()` → Prometheus
8. **Consistent hash ring** for tenant-to-Kafka-partition routing
9. **ClickHouse tables** with CODEC annotations (`DoubleDelta`, `T64`, `Gorilla`, `ZSTD`). Query quotas per tenant. `sampling_decision` field

**Week 3 — Integration + Testing:**
10. **Kafka → ClickHouse consumer:** JDBC batch inserts (500ms or 10K rows)
11. **`dlq-inspector` CLI:** list, inspect, replay, discard with audit trail
12. **Docker Compose dev environment** (with Temporal server, Schema Registry, Milvus 2.5)
13. **k6 contract/regression test suite** (runs on every CI push):

```javascript
// k6/contract/ingest-e2e.js
import { check } from 'k6';
import grpc from 'k6/net/grpc';

export const options = {
    thresholds: {
        'checks': ['rate==1.0'],           // 100% of checks must pass
        'grpc_req_duration': ['p(95)<500'], // ingest <500ms
    },
    iterations: 1,  // single run per CI push
};

export default function () {
    // 1. Ingest 1000 spans via OTel gRPC
    const client = new grpc.Client();
    client.load(['proto'], 'telemetry.proto');
    client.connect('otel-collector:4317');

    const traceId = generateTraceId();
    for (let i = 0; i < 1000; i++) {
        client.invoke('nexus.ingestion.v1.TelemetryService/ExportTraces', {
            spans: [{ trace_id: traceId, span_id: `span-${i}`, service_name: 'k6-test' }],
        });
    }

    // 2. Wait up to 5s for spans to appear in ClickHouse
    let found = 0;
    for (let attempt = 0; attempt < 10; attempt++) {
        const res = http.post('http://query-api:8088/v1/query/traces', JSON.stringify({
            query: `SELECT count() FROM nexus.traces WHERE trace_id = '${traceId}'`,
        }));
        found = JSON.parse(res.body).count;
        if (found >= 1000) break;
        sleep(0.5);
    }

    check(found, { '1000 spans in ClickHouse within 5s': (f) => f >= 1000 });

    // 3. Verify DLQ is empty (no malformed spans from valid input)
    const dlqCount = getDlqCount('raw.traces.dlq');
    check(dlqCount, { 'DLQ empty for valid input': (c) => c === 0 });
}
```

14. **k6 load test** at 500K events/sec (pre-release gate, not CI)

**Deliverables:**
- [x] Mono-repo scaffold
- [x] Schema Registry (operational, CI check)
- [x] Flyway migrations V1–V6
- [x] Kafka cluster + DLQ topics
- [x] OTel Collector fleet (Grafana Alloy)
- [x] `ingestion-gateway` (normalized OTel only)
- [x] Bloom filter (rotating dual-filter)
- [x] ClickHouse tables (CODEC-optimized)
- [x] `dlq-inspector` CLI
- [x] k6 contract test suite (CI on every push)
- [x] k6 load test suite (pre-release)
- [x] Docker Compose dev environment

---

### Phase 2 — Stream Processing + Correlation (Weeks 4–6)

> **Goal:** 3 Flink pipelines + **watermark strategy** + **S3 checkpointing (required deliverable)** + alert engine + **Correlation Engine** + DLQ side outputs

> [!IMPORTANT]
> **Flink checkpointing is a required deliverable in Phase 2**, not an optional Phase 6 add-on. Without it, Phase 6 chaos testing cannot validate state recovery.

**Week 4 — Flink Pipelines:**
1. **Watermark strategy decision** (documented in `docs/watermark-strategy.md`):

```java
// Decision: Bounded out-of-orderness with 2-second tolerance
// Rationale: Mobile SDKs and network jitter cause out-of-order delivery.
// 2s balances completeness vs latency. Traces arriving >2s late are handled
// by late-data side outputs, not dropped silently.

WatermarkStrategy
    .<TelemetryEvent>forBoundedOutOfOrderness(Duration.ofSeconds(2))
    .withTimestampAssigner((event, timestamp) -> event.getTimestampNanos() / 1_000_000)
    .withIdleness(Duration.ofMinutes(1));  // handle idle partitions

// Late data side output (not dropped — routed to a "late arrivals" topic)
OutputTag<TelemetryEvent> LATE_TAG = new OutputTag<>("late-data") {};
```

2. **Flink Job A (Metric Aggregation):** Sliding windows (1m/5m/1h), tumbling window for SLO. **Watermark: BoundedOutOfOrderness(2s)**. DLQ side output for malformed metrics. Late data → `raw.metrics.late` topic
3. **Flink Job B (Anomaly Scoring):** Z-score vs rolling baseline, 3σ tagging. **Same watermark**. DLQ side output for corrupt spans
4. **Flink Job C (Log Pattern Matching):** Aho-Corasick, pattern library in Upstash Redis (hot-reloadable). DLQ side output

**Week 5 — Checkpointing + Alert Engine:**
5. **Flink checkpointing (REQUIRED deliverable):**

```yaml
# flink-conf.yaml — not optional, must be configured before Phase 6
state.backend: rocksdb
state.backend.rocksdb.memory.managed: true
state.backend.incremental: true
state.checkpoints.dir: s3://nexus-flink-checkpoints/
state.savepoints.dir: s3://nexus-flink-savepoints/
execution.checkpointing.interval: 60000        # 60 seconds
execution.checkpointing.timeout: 120000         # 120s timeout
execution.checkpointing.max-concurrent-checkpoints: 1
execution.checkpointing.min-pause: 30000
execution.checkpointing.mode: EXACTLY_ONCE
restart-strategy: fixed-delay
restart-strategy.fixed-delay.attempts: 3
restart-strategy.fixed-delay.delay: 30s
```

6. CI savepoint protocol: pre-deploy savepoints triggered before Helm upgrade
7. Build `alert-engine`: CQRS + event sourcing + priority queue + Java 21 Virtual Threads
8. SLO evaluator: error budget burn rate (2× and 10× burn rates)

**Week 6 — Correlation Engine:**
9. **Build Correlation Engine** (in alert-engine, post-processing step):
   - 5-minute sliding window per tenant
   - Step 1: Group alerts by blast-radius overlap (Neo4j GDS BFS)
   - Step 2: DBSCAN on alert embedding vectors (cosine >0.85 = same cluster)
   - Step 3: Promote cluster → Incident, suppress child alerts
   - Emit `incident.events` to Kafka
10. DLQ monitoring alert (Prometheus, >10 events/min threshold)
11. Checkpoint completion lag → Prometheus alert

**Deliverables:**
- [x] 3 Flink jobs with DLQ side outputs and late-data handling
- [x] Watermark strategy document (`docs/watermark-strategy.md`)
- [x] Flink S3 checkpointing (REQUIRED — incremental RocksDB, 60s)
- [x] CI savepoint protocol
- [x] `alert-engine` with CQRS + event sourcing
- [x] Correlation Engine (DBSCAN + blast radius)
- [x] SLO evaluator
- [x] DLQ + checkpoint monitoring alerts

---

### Phase 3 — AI Intelligence Layer (Weeks 7–9)

> **Goal:** **Temporal** durable workflows + **LiteLLM proxy** + **OpenFeature flags** + **tail-based sampling** + **Milvus 2.5 hybrid search** + RAG

> [!IMPORTANT]
> **LiteLLM replaces the custom LLM Router.** Single YAML config controls all model routing, cost tracking, and fallback — no custom circuit breaker code needed.

**Week 7 — LiteLLM + Temporal:**
1. **Deploy LiteLLM proxy** (single config file controls everything):

```yaml
# ai/litellm/litellm_config.yaml
model_list:
  - model_name: "investigator"
    litellm_params:
      model: "openai/gpt-4o"
      api_key: "os.environ/OPENAI_API_KEY"
      max_retries: 3
      timeout: 30
    model_info:
      description: "Primary investigator model — needs function calling"

  - model_name: "hypothesis"
    litellm_params:
      model: "openai/gpt-4o-mini"     # 15× cheaper, sufficient for CoT ranking
      api_key: "os.environ/OPENAI_API_KEY"
      max_retries: 3
      timeout: 30

  - model_name: "remediation"
    litellm_params:
      model: "openai/gpt-4o"           # highest stakes — runbooks must be accurate
      api_key: "os.environ/OPENAI_API_KEY"
      max_retries: 3
      timeout: 30

  # Fallback chain: gpt-4o → Claude → Ollama
  - model_name: "investigator"
    litellm_params:
      model: "anthropic/claude-3-5-sonnet-20241022"
      api_key: "os.environ/ANTHROPIC_API_KEY"
  - model_name: "investigator"
    litellm_params:
      model: "ollama/llama3:70b"
      api_base: "http://ollama:11434"

litellm_settings:
  drop_params: true
  set_verbose: false
  max_budget: 500            # $500/day hard limit
  budget_duration: "1d"

router_settings:
  routing_strategy: "simple-shuffle"  # tries models in order, falls back on failure
  num_retries: 2
  retry_after: 5
  allowed_fails: 3            # circuit breaker: 3 fails → skip provider
  cooldown_time: 30           # 30s recovery
```

2. **Deploy Temporal server** (compose + K8s). Register task queue `ai-investigations`
3. **Build Temporal investigation workflow** (3 activities: Investigate → Hypothesize → Remediate). All LLM calls route through LiteLLM proxy at `http://litellm-proxy:4000`

**Week 8 — Feature Flags + Sampling:**
4. **Deploy Flagsmith.** Configure OpenFeature SDK. Create flags:
   - `ai.investigation.enabled` (per-tenant toggle)
   - `ai.model.override` (force model — kill-switch)
   - `ai.sampling.rate` (% of incidents investigated)
   - `audit.backend` (postgres | fabric)
   - `correlation.enabled` (per-tenant)
5. **Tail-based sampling** for embedding cost:
   - OTel Collector already does tail-sampling (Phase 1)
   - Vector-indexer only embeds `RECORD_AND_SAMPLE` spans (error + slow)
   - **99.9% embedding cost reduction** ($36K/hr → $36/hr)

**Week 9 — Milvus 2.5 + RAG:**
6. **Deploy Milvus 2.5** with hybrid vector + BM25:
   - `partition_key_field: "tenant_id"` for data isolation
   - BM25 function on `error_message` field for keyword match
   - Hybrid search with RRF fusion for RAG retrieval
   - Pre-create partitions during tenant onboarding
7. **Build `ai-orchestrator`:** FastAPI + Temporal worker. Routes through LiteLLM. Hybrid search for runbook retrieval (keyword on error codes + semantic on context)
8. **Sampling-aware `vector-indexer`:** Only embeds spans where `sampling_decision=RECORD_AND_SAMPLE`
9. Prompt caching: SHA-256 → Upstash Redis (1h TTL)

**Deliverables:**
- [x] LiteLLM proxy (deployed, config-driven routing + cost tracking)
- [x] Temporal investigation workflows (durable, crash-safe)
- [x] OpenFeature + Flagsmith (5 flags configured)
- [x] Milvus 2.5 hybrid search (vector + BM25 + tenant partitioning)
- [x] Sampling-aware `vector-indexer` (99.9% cost reduction)
- [x] `ai-orchestrator` with hybrid RAG
- [x] Prompt cache

---

### Phase 4 — Graph + Security + Gateway (Weeks 10–12)

> **Goal:** **Neo4j GDS** + **Kong north-south gateway** + Istio east-west mesh + tenant provisioner

**Week 10 — Neo4j GDS:**
1. **Build `graph-service` with Neo4j GDS** (not APOC):
   - Pre-project tenant graphs at startup: `CALL gds.graph.project(...)`
   - Refresh on `topology.changes` Kafka events
   - Blast radius: `gds.bfs.stream` (10–100× faster than APOC at 1K+ services)
   - Weighted impact: `gds.shortestPath.dijkstra.stream` with `weight` property
2. Topology change detection: diff incoming vs projected graph

**Week 11 — Kong + Istio:**
3. **Deploy Kong OSS** as north-south API gateway (separate from Istio):

```yaml
# gateway/kong.yaml — declarative config
_format_version: "3.0"

services:
  - name: query-api
    url: http://query-api:8088
    routes:
      - name: query-api-route
        paths: ["/v1/", "/v2/", "/graphql"]
        strip_path: false

  - name: ingestion-api
    url: http://ingestion-gateway:8080
    routes:
      - name: ingest-route
        paths: ["/v1/traces/", "/v1/metrics/", "/v1/logs/"]

plugins:
  - name: key-auth              # API key validation for external consumers
    config:
      key_names: ["X-API-Key"]

  - name: rate-limiting          # Global rate limiting (complements per-tenant Upstash Redis limits)
    config:
      minute: 1000
      policy: redis
      redis_host: upstash-redis

  - name: request-transformer    # Add tenant context from API key lookup
    config:
      add:
        headers: ["X-Tenant-ID:$(consumer.custom_id)"]

  - name: http-log              # Request logging for audit
    config:
      http_endpoint: http://audit-service:8086/v1/audit/api-access
      content_type: application/json

  - name: correlation-id        # Trace correlation
    config:
      header_name: X-Request-ID
```

**Traffic separation:**
- **Kong (north-south):** External clients → API gateway → internal services. Handles: API key auth, global rate limits, request logging, CORS
- **Istio (east-west):** Internal service → service. Handles: mTLS, retries, circuit breaking, traffic splitting

4. Deploy Istio for east-west mTLS between all internal services

**Week 12 — Auth + Provisioner:**
5. OAuth2 AS (Spring Authorization Server). Client credentials + PKCE
6. OPA + Rego policies. Vault: dynamic DB creds, PKI, SPIFFE/SPIRE
7. **Build `tenant-provisioner`** (Temporal workflow): provisions across all systems:
   - PostgreSQL tenant record
   - Kafka partition assignment
   - ClickHouse row policy
   - Vault AppRole
   - Neo4j GDS subgraph
   - Upstash Redis rate limits
   - **Milvus 2.5 partition creation** (new)
   - **Flagsmith tenant environment** (new)
   - **Kong consumer + API key** (new)

**Deliverables:**
- [x] `graph-service` (Neo4j GDS — BFS + Dijkstra)
- [x] Kong OSS gateway (API keys, global rate limit, request logging)
- [x] Istio mTLS (east-west)
- [x] `auth-service` (OAuth2, SPIFFE)
- [x] OPA policies, Vault
- [x] `tenant-provisioner` (provisions 9 systems atomically)

---

### Phase 5 — Audit (Weeks 13–15)

> **Goal:** **PG append-only hash-chain** (default) + **integrity verification endpoint** + Fabric adapter (feature-flagged)

> [!IMPORTANT]
> **Major change from v1:** Hyperledger Fabric is no longer the default. PostgreSQL append-only ledger with cryptographic hash chain is the default audit backend. Fabric is available only for regulated tenants via the `audit.backend` feature flag. This cuts ~40 hours of setup and ongoing ops burden.

**Week 13 — PostgreSQL Ledger:**
1. **Build `audit-service`** with ports-and-adapters:
   - `AuditPort` interface: `recordEvent(AuditEvent) → AuditRecord`
   - `PostgresLedgerAdapter` (default): append-only, hash-chain (SHA-256), `autovacuum_enabled=false`, revoked DELETE/UPDATE
2. Adapter selection via OpenFeature flag `audit.backend` per tenant

**Week 14 — Verification + API:**
3. **Audit integrity verification endpoint:**

```java
// GET /v1/audit/verify?tenant_id=...&from=2025-01-01T00:00:00Z&to=2025-03-01T00:00:00Z
@GetMapping("/v1/audit/verify")
public ResponseEntity<ChainVerificationResult> verifyAuditChain(
        @RequestParam UUID tenantId,
        @RequestParam Instant from,
        @RequestParam Instant to) {

    // Works for BOTH PostgreSQL ledger and Fabric — same interface
    AuditPort adapter = auditAdapterFactory.getAdapter(tenantId);
    ChainVerificationResult result = adapter.verifyChain(tenantId, from, to);

    // result: { valid: true, records_checked: 12847, from: "...", to: "..." }
    // or:     { valid: false, tampered_at_record: 8923, expected_hash: "abc", actual_hash: "def" }
    return ResponseEntity.ok(result);
}
```

4. GraphQL API for audit trail queries (cursor-based pagination)

**Week 15 — Fabric Adapter (Optional):**
5. **For regulated tenants only:** Hyperledger Fabric network (3 orderers, 2 peers, WASM chaincode)
6. `FabricAdapter` implements same `AuditPort` interface — IPFS off-chain, CID on-chain
7. Verification endpoint works identically for both backends
8. Compliance report generator: SOC2/PCI-DSS evidence PDF (K8s CronJob)

**Deliverables:**
- [x] `audit-service` (PG hash-chain default)
- [x] `GET /v1/audit/verify` endpoint (works for both backends)
- [x] Fabric adapter (optional, feature-flagged)
- [x] GraphQL audit API
- [x] Compliance report generator

---

### Phase 6 — Production Hardening (Weeks 16–18)

> **Goal:** **Chaos Mesh** + **operational runbooks** (feed AI RAG) + **Pact contracts** + distributed tracing + API versioning

> [!IMPORTANT]
> **Chaos Mesh replaces ad-hoc chaos engineering.** Provides network partition and clock-skew scenarios — not just pod kills. These are the scenarios that break distributed consensus and reveal real weaknesses.

**Week 16 — Chaos Mesh + Tracing:**
1. **Deploy Chaos Mesh.** Define experiment CRDs:

```yaml
# chaos/network-partition.yaml — isolate Flink from Kafka
apiVersion: chaos-mesh.org/v1alpha1
kind: NetworkChaos
metadata:
  name: flink-kafka-partition
spec:
  action: partition
  mode: all
  selector:
    namespaces: [nexus]
    labelSelectors:
      app: stream-processor
  direction: both
  target:
    selector:
      labelSelectors:
        app: kafka
  duration: "60s"
```

```yaml
# chaos/clock-skew.yaml — test watermark handling with time drift
apiVersion: chaos-mesh.org/v1alpha1
kind: TimeChaos
metadata:
  name: flink-clock-skew
spec:
  mode: all
  selector:
    labelSelectors:
      app: stream-processor
  timeOffset: "+5s"           # 5-second clock drift
  duration: "120s"
```

```yaml
# chaos/kafka-leader-reelection.yaml — kill Kafka broker, force leader re-election
apiVersion: chaos-mesh.org/v1alpha1
kind: PodChaos
metadata:
  name: kafka-leader-kill
spec:
  action: pod-kill
  mode: one
  selector:
    labelSelectors:
      app: kafka
  duration: "30s"
```

2. **Chaos test verification matrix:**

| Chaos Experiment | Expected Behavior | Verified By |
|-----------------|-------------------|-------------|
| Flink pod kill | Checkpoint restore, <60s gap | k6 contract test: no missing spans |
| Kafka leader re-election | Producer retries, <5s latency spike | Prometheus: producer error rate <1% |
| Network partition (Flink ↔ Kafka) | DLQ captures, consumer resumes | DLQ count > 0, no data loss |
| Clock skew (+5s on Flink) | Watermark handles drift | Metric windows still correct |
| AI orchestrator crash | Temporal auto-resumes workflow | `temporal workflow show`: resumed |
| LLM provider outage | LiteLLM falls back to next model | LiteLLM dashboard: fallback count > 0 |
| Neo4j GDS crash | Graph re-projected on restart | Blast radius query returns within 30s |

3. **Distributed tracing:** OTel Java Agent on every service. `traceparent` in Kafka headers. Grafana Tempo. Latency waterfall dashboard

**Week 17 — Runbooks + Pact:**
4. **Operational runbooks** (required deliverable — feeds AI RAG pipeline):

| Runbook | Scenario | Key Steps |
|---------|----------|-----------|
| `kafka-leader-reelection.md` | Broker failure, partition leader change | Monitor ISR, verify RF=3, check consumer lag |
| `flink-checkpoint-failure.md` | Checkpoint timeout, RocksDB corruption | Check S3 access, verify checkpoint interval, inspect savepoints |
| `milvus-index-rebuild.md` | Index corruption, slow ANN queries | Flush WAL, rebuild HNSW index, verify recall@10 |
| `redis-eviction-pressure.md` | Memory limit hit, key evictions | Check maxmemory policy, identify hot keys, scale Upstash tier |
| `clickhouse-merge-stall.md` | Too many parts, merge backlog | Check `system.merges`, increase merge threads, partition pruning |
| `neo4j-gds-projection-stale.md` | GDS graph out of sync with topology | Re-run `gds.graph.project`, check `topology.changes` consumer |

> These runbooks are stored in `runbooks/` and indexed by the vector-indexer into Milvus 2.5 for RAG retrieval. The system is self-aware — it can diagnose its own failure modes.

5. **Pact contract tests in CI:**
   - Every API consumer (notification-service, dashboard) defines Pact contract
   - `query-api` runs Pact verification in CI — failure blocks deployment
   - Contract tests prevent silent breaking changes during the 18-week development

6. **API versioning:** `/v1`, `/v2` endpoints. `Sunset` headers. Kong version routing

**Week 18 — Load Testing + Docs:**
7. **k6 load testing:** 10M events/sec, 1000 VUs. Measure P50/P95/P99 at every layer boundary
8. Self-monitoring: NexusObserver → OTel SDK → dogfooding
9. Helm charts for all services (including OTel Collector, Kong, LiteLLM, Temporal)
10. Documentation: ADRs, OpenAPI 3.1, watermark strategy doc, runbooks

**Deliverables:**
- [x] Chaos Mesh experiments (network partition, clock skew, pod failure, leader re-election)
- [x] Chaos verification matrix (7 scenarios with expected behavior)
- [x] 6 operational runbooks (indexed in Milvus for RAG)
- [x] Pact contract tests in CI (consumer + provider)
- [x] Distributed tracing (Tempo + waterfall dashboard)
- [x] API v1/v2 versioning with Sunset headers
- [x] k6 load tests at 10M events/sec
- [x] Helm charts for all 14 services
- [x] ADRs, OpenAPI 3.1, documentation

---

## 11. Architecture Deepening Recommendations

Unchanged from v4. Three candidates: Collapse Ingestion Pipeline (Strong), Deepen Alert+Correlation Module (Strong), Unify AI Investigation Pipeline (Strong).

---

## 12. Scalability & Performance Architecture

### Write Path

```
OTel Collectors (protocol translation, tail-sampling)
  → Kong Gateway (API key, global rate limit, logging)
    → Ingestion Gateway (normalized OTel, per-tenant rate limit, dedup)
      → Kafka (128 partitions, Schema Registry)
        → Flink (100 slots, 60s S3 checkpoints, 2s watermarks, DLQ)
          → ClickHouse (CODEC-optimized, 4-8× compression)
```

### Read Path

```
Kong Gateway → per-tenant API key auth + global rate limit
  → Query API → Upstash Redis cache + per-tenant rate limit (100 RPM)
    → ClickHouse (query quotas: 30s timeout, 4GB memory)
    → GraphQL (depth 10, cost 200)
    → Pact-verified contracts
```

### AI Path

```
OpenFeature flag check → enabled? → sampling rate → proceed
  → Temporal workflow start (durable, crash-safe, inspectable)
    → LiteLLM proxy: gpt-4o → claude → ollama (config-driven fallback)
    → Hypothesis via gpt-4o-mini (-90% cost)
    → RAG via Milvus 2.5 hybrid search (vector + BM25)
    → Only sampled error/slow spans embedded (99.9% cost cut)
```

---

## 13. Bloom Filter Implementation

Unchanged from v4. Rotating dual-filter, atomic Lua rotation, 14GB per shard, Prometheus metric.

---

## 14. Flink Checkpointing, Watermarks & Recovery

### Watermark Strategy

> [!IMPORTANT]
> **Bounded out-of-orderness with 2-second tolerance.** Mobile SDKs and network jitter cause out-of-order delivery. 2s balances completeness vs latency. Late data (>2s) goes to side output, not dropped.

```java
// All 3 Flink jobs use this watermark strategy
WatermarkStrategy.<TelemetryEvent>forBoundedOutOfOrderness(Duration.ofSeconds(2))
    .withTimestampAssigner((event, ts) -> event.getTimestampNanos() / 1_000_000)
    .withIdleness(Duration.ofMinutes(1));  // handle idle partitions from low-traffic tenants

// Late data side output — not dropped, routed to late-arrivals topic
OutputTag<TelemetryEvent> LATE_TAG = new OutputTag<>("late-data") {};

// In ProcessFunction:
if (event.getTimestamp() < ctx.timerService().currentWatermark()) {
    ctx.output(LATE_TAG, event);  // → raw.{signal}.late topic
    lateEventCounter.inc();
} else {
    // normal processing
}
```

**Design rationale** (documented in `docs/watermark-strategy.md`):
- **Why 2s?** Analysis of OTel collector logs shows 99.5% of spans arrive within 1.5s. 2s provides margin
- **Why not event-time periodic?** BoundedOutOfOrderness is simpler and sufficient for this use case
- **Late data handling:** Side output to `raw.{signal}.late` topic, not dropped. Can be reprocessed if needed
- **Idle partitions:** `withIdleness(1min)` prevents watermark stalls from low-traffic tenant partitions

### Checkpointing

Incremental RocksDB → S3 (60s interval), fixed-delay restart (3 retries, 30s), CI savepoint protocol. Unchanged from v4.

---

## 15–17. OTel Collector, Correlation Engine, Security

Unchanged from v4.

---

## 18. AI Agent Architecture & LiteLLM Router

> [!IMPORTANT]
> **LiteLLM replaces the custom LLM Router.** Single YAML config controls model routing, cost tracking ($500/day budget), fallback chains, and circuit breakers. No custom code needed.

### LiteLLM vs Custom Router

| Feature | Custom Router (v4) | LiteLLM Proxy (v5) |
|---------|-------------------|---------------------|
| Model routing | Custom Python code | YAML config |
| Cost tracking | Manual metrics | Built-in dashboard |
| Circuit breaker | Custom Redis state | Built-in `allowed_fails` + `cooldown_time` |
| Budget limits | Not implemented | `max_budget: 500`, `budget_duration: "1d"` |
| Fallback chain | Custom fallback logic | Same model_name → multiple providers |
| New provider | Code change + deploy | YAML change + restart proxy |

### Agent-to-Model Mapping (via LiteLLM config)

| Agent | Model Name | Primary Provider | Fallback Chain |
|-------|-----------|-----------------|----------------|
| **Investigator** | `investigator` | gpt-4o | claude-3-5-sonnet → ollama/llama3:70b |
| **Hypothesis** | `hypothesis` | gpt-4o-mini (15× cheaper) | gpt-4o → claude → ollama |
| **Remediation** | `remediation` | gpt-4o | claude → ollama |

### Usage from AI Orchestrator

```python
# All LLM calls route through LiteLLM proxy — single endpoint
import litellm

response = litellm.completion(
    model="investigator",                  # maps to gpt-4o with fallback chain
    messages=[{"role": "user", "content": prompt}],
    api_base="http://litellm-proxy:4000",  # LiteLLM proxy
    timeout=30,
)
```

---

## 19–20. Temporal Workflows, Feature Flags

Unchanged from v4. Temporal durable investigation workflows. OpenFeature + Flagsmith with 5 flags.

---

## 21. Audit Architecture — Append-Only Ledger

### PostgreSQL Hash-Chain (Default) — unchanged from v4

### Integrity Verification Endpoint (NEW in v5)

```
GET /v1/audit/verify?tenant_id={uuid}&from={iso8601}&to={iso8601}
```

```java
@GetMapping("/v1/audit/verify")
public ResponseEntity<ChainVerificationResult> verifyAuditChain(
        @RequestParam UUID tenantId,
        @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) Instant from,
        @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) Instant to) {

    // Works for BOTH PostgreSQL ledger and Fabric
    AuditPort adapter = auditAdapterFactory.getAdapter(tenantId);
    ChainVerificationResult result = adapter.verifyChain(tenantId, from, to);
    return ResponseEntity.ok(result);
}

// Response (valid):
// { "valid": true, "records_checked": 12847, "from": "...", "to": "...", "backend": "postgres" }
//
// Response (tampered):
// { "valid": false, "tampered_at_record": 8923,
//   "expected_hash": "abc123...", "actual_hash": "def456...", "backend": "postgres" }
```

**Implementation for PostgreSQL adapter:**
```java
public ChainVerificationResult verifyChain(UUID tenantId, Instant from, Instant to) {
    List<AuditRow> rows = jdbc.query(
        "SELECT id, payload_hash, prev_hash FROM audit_events " +
        "WHERE tenant_id = ? AND created_at BETWEEN ? AND ? ORDER BY id ASC",
        auditRowMapper, tenantId, from, to);

    // Re-compute hash chain and verify
    String expectedPrev = getHashBefore(tenantId, from);  // chain continuity
    for (AuditRow row : rows) {
        String expected = sha256(expectedPrev + row.payloadHash());
        if (!expected.equals(row.prevHash())) {
            return ChainVerificationResult.tampered(row.id(), expected, row.prevHash());
        }
        expectedPrev = row.prevHash();
    }
    return ChainVerificationResult.valid(rows.size(), from, to);
}
```

**Implementation for Fabric adapter:** Queries Fabric world state (CouchDB) and verifies block hashes via Fabric SDK — same interface, different implementation.

---

## 22–27. Neo4j GDS, Tracing, Embedding Sampling, Tenant Provisioner, Flyway, Pact

Unchanged from v4. 

Tenant provisioner now provisions **9 systems** atomically: PostgreSQL, Kafka, ClickHouse, Vault, Neo4j GDS, Upstash Redis, Milvus 2.5, Flagsmith, **Kong consumer + API key** (v5).

---

## 28. North-South API Gateway — Kong

> [!IMPORTANT]
> **Kong OSS handles north-south (external → internal) traffic.** Istio handles east-west (internal ↔ internal) traffic. Separate concerns: Kong does API key auth, global rate limiting, request logging. Istio does mTLS, retries, circuit breaking.

```mermaid
graph LR
    subgraph "External"
        CLIENT[API Consumers<br/>Dashboards · CI/CD · Operators]
    end

    subgraph "North-South (Kong)"
        KONG[Kong OSS<br/>:8000 HTTP / :8443 HTTPS<br/>API Key Auth<br/>Global Rate Limit<br/>Request Logging<br/>Correlation ID]
    end

    subgraph "East-West (Istio)"
        MESH[Istio Service Mesh<br/>mTLS<br/>Retries<br/>Circuit Breaking<br/>Traffic Splitting]
    end

    subgraph "Services"
        QA[query-api]
        AE[alert-engine]
        GS[graph-service]
    end

    CLIENT -->|HTTPS + API Key| KONG
    KONG -->|HTTP + X-Tenant-ID header| QA
    QA -.->|mTLS via Istio| AE
    AE -.->|mTLS via Istio| GS
```

Kong config: see Phase 4 for full `kong.yaml`.

---

## 29. Chaos Engineering — Chaos Mesh

> [!IMPORTANT]
> **Chaos Mesh replaces ad-hoc chaos (Chaos Monkey / manual pod kills).** Provides declarative CRDs for network partition, clock skew, IO stress — the scenarios that actually break distributed systems, not just pod restarts.

See Phase 6 for full experiment definitions and verification matrix.

### Why Chaos Mesh over Alternatives

| Tool | Limitation | Chaos Mesh Advantage |
|------|-----------|---------------------|
| Chaos Monkey | Pod kills only | Network partition, clock skew, IO fault, DNS error |
| Manual `kubectl delete pod` | One-shot, no schedule | CRD-based, repeatable, CI-integrated |
| LitmusChaos | Heavier operator, complex RBAC | Simpler, Dashboard UI, fine-grained selectors |

---

## 30. Kubernetes Infrastructure

HPA + KEDA scaling, resource allocation. Now includes Helm charts for: `otel-collector`, `kong-gateway`, `litellm-proxy`, `temporal`, all 10 app services.

---

## 31. SLOs & Operational Metrics

| Signal | SLO Target | Alert Threshold |
|--------|-----------|-----------------|
| Ingest P99 Latency | <50ms | >75ms for 5min |
| End-to-end Alert Latency | <100ms P99 | >200ms for 5min |
| Ingestion Availability | 99.99% | Error rate >0.05% |
| Kafka Consumer Lag | <10K | >100K sustained 2min |
| Alert-to-Incident Ratio | >10:1 | <3:1 (correlation failing) |
| Temporal Workflow Failure Rate | <1% | >5% for 10min |
| LLM Agent P95 Response | <10s | >25s or timeout >5% |
| LiteLLM Daily Spend | <$500 | >$400 (approaching budget) |
| Embedding Cost/Hour | <$50 | >$100 |
| ClickHouse Query P99 | <2s | >5s for 5min |
| DLQ Event Rate | <1/min | >10/min for 2min |
| Flink Checkpoint Duration | <60s | >120s |
| Flink Late Data Rate | <0.5% | >2% of events arriving >2s late |
| Bloom Filter Saturation | <80% | >90% |
| Audit Chain Integrity | 100% valid | Any tamper detected |
| Pact Verification | 100% pass | Any failure blocks deploy |
| GDS Projection Freshness | <60s | >5min stale |
| k6 Contract Tests | 100% pass | Any failure blocks merge |
| Kong Gateway P99 | <10ms | >50ms for 5min |

---

## 32. Engineering Recommendations

### Critical Decisions (All Resolved)

| Decision | Resolution | Rationale |
|----------|-----------|-----------|
| **Project Structure** | Mono-repo, Gradle multi-module | Shared protos, Helm, Testcontainers |
| **Redis** | Upstash Redis (serverless) | Per-request pricing, global replication |
| **Schema Evolution** | Confluent Schema Registry, BACKWARD_TRANSITIVE | Prevents silent corruption |
| **OTel Collection** | Grafana Alloy collector fleet | Decouples protocol handling from business logic |
| **Alert Noise** | Correlation Engine (DBSCAN + blast radius) | 50 alerts → 1 incident |
| **LLM Routing** | **LiteLLM proxy** (config-driven) | Routing + cost + fallback in one YAML. No custom code |
| **AI Durability** | Temporal workflows | Crash-safe, inspectable, auto-resume |
| **AI Rollout** | OpenFeature + Flagsmith | Per-tenant toggles, kill-switches, no redeploy |
| **Embedding Cost** | Tail-based sampling | 99.9% cost reduction |
| **Vector Search** | **Milvus 2.5 hybrid** (vector + BM25) | Better RAG: keyword on error codes + semantic on context |
| **Graph Algorithms** | Neo4j GDS (not APOC) | 10–100× faster BFS/Dijkstra |
| **North-South Traffic** | **Kong OSS** | API keys, global rate limit, logging — separate from Istio E-W |
| **Audit** | PG append-only hash-chain (default) | 1/10th ops vs Fabric. Fabric via flag |
| **Audit Verification** | **`GET /v1/audit/verify`** | Hash chain verification for both PG and Fabric |
| **Vector Isolation** | Milvus `partition_key_field: tenant_id` | Tenant data isolation |
| **DB Migrations** | Flyway (versioned, no manual DDL) | No schema drift |
| **API Contracts** | Pact consumer-driven contracts | Silent breakage impossible |
| **Flink Watermarks** | **BoundedOutOfOrderness(2s)** | Handles mobile SDK jitter, late data to side output |
| **Chaos Testing** | **Chaos Mesh** (not Chaos Monkey) | Network partition, clock skew, not just pod kills |
| **Operational Runbooks** | **6 runbooks in `runbooks/`** | Feed AI RAG pipeline — system is self-aware |
| **CI Testing** | **k6 contract tests on every push** | 1K spans → ClickHouse in 5s |
| **ClickHouse** | CODEC-optimized | 4–8× compression |
| **Query Safety** | Per-tenant rate limiting + CH quotas + GQL limits | No single-tenant saturation |
| **Tenant Lifecycle** | Temporal: provisions 9 systems atomically | No manual steps |

### Architecture Principles

> [!IMPORTANT]
> **Design for Depth, Not Breadth.** Every module should have a small interface hiding significant implementation.

> [!TIP]
> **Seam Discipline:** One adapter means a hypothetical seam. Two adapters (production + test) means a real one. The audit service now has three justified adapters: PG ledger + Fabric + test mock.

1. **Everything foundational in Week 1** — Schema Registry, Flyway, DLQ topics, OTel Collectors. Retrofitting any of these is painful. Build on solid ground.

2. **Never silently drop data** — DLQ on all Flink jobs. Late data side outputs with 2s watermark tolerance. Pact contracts on all API boundaries. Schema Registry on all Kafka topics.

3. **Correlation is core IP** — The DBSCAN + blast radius Correlation Engine is the single most valuable differentiator. 50 alerts → 1 incident → 1 investigation → 1 runbook.

4. **Config over code for routing** — LiteLLM proxy: one YAML file controls model routing, cost budgets, and fallback chains. No custom circuit breaker code.

5. **Chaos tests that matter** — Chaos Mesh: network partition and clock skew reveal real distributed system bugs. Pod kills are the easy case. Test the hard cases.

6. **System is self-aware** — Operational runbooks stored in `runbooks/`, indexed in Milvus 2.5 (hybrid BM25 + vector), retrieved by the Remediation agent via RAG. NexusObserver can diagnose and remediate its own failure modes.

---

*NexusObserver Complete Design Document · v5.0 · 30 architectural gaps closed · Production-grade architecture*
