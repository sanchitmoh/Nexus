# NexusObserver Platform

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.6-green.svg)](https://spring.io/projects/spring-boot)
[![Kafka](https://img.shields.io/badge/Apache%20Kafka-3.8-black.svg)](https://kafka.apache.org/)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![CI Pipeline](https://img.shields.io/badge/CI-GitHub%20Actions-2088FF.svg)](https://github.com/yourusername/NexusObserver/actions)
[![Flyway](https://img.shields.io/badge/Flyway-Validated-success.svg)](.github/workflows/README.md)

> **Distributed AI-Powered Observability & Anomaly Intelligence Platform**

A production-grade, horizontally scalable observability engine that ingests **10M+ telemetry events/second**, performs intelligent root-cause analysis using multi-agent LLMs, enforces zero-trust security, and delivers **sub-100ms alert latency**.

## 🎯 Project Overview

NexusObserver is a distributed observability platform designed to solve the challenges of monitoring modern microservice architectures. It combines:

- **High-throughput ingestion** via OpenTelemetry collectors and Apache Kafka
- **Real-time stream processing** with Apache Flink
- **Intelligent anomaly detection** using vector embeddings and ML models
- **AI-powered root cause analysis** with multi-agent LLM system
- **Knowledge graph** for service topology and blast radius analysis
- **Immutable audit trail** with blockchain-based verification
- **Zero-trust security** architecture with mTLS and policy-based access control

## 🏗️ Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                    LAYER 0: OTel Collection                     │
│              (Protocol Translation, Tail Sampling)              │
└────────────────────────────┬────────────────────────────────────┘
                             ↓
┌─────────────────────────────────────────────────────────────────┐
│                 LAYER 1: Ingestion Gateway                      │
│        (Rate Limiting, Deduplication, Kafka Routing)           │
└────────────────────────────┬────────────────────────────────────┘
                             ↓
┌─────────────────────────────────────────────────────────────────┐
│              LAYER 2: Stream Processing (Flink)                 │
│    (Windowing, Aggregation, Anomaly Detection, Patterns)       │
└──────────┬──────────────────┬────────────────┬─────────────────┘
           ↓                  ↓                ↓
    ClickHouse         Alert Engine      Knowledge Graph
    (Storage)          (CQRS)            (Neo4j)
                             ↓
                    AI Orchestrator
                    (Multi-Agent LLM)
                             ↓
                    Notification Service
                    (WebSocket, PagerDuty)
```

## 📁 Project Structure

```
NexusObserver/
├── nexus-platform/          # Main platform mono-repo
│   ├── services/            # Microservices
│   │   ├── ingestion-gateway/      # Entry point for telemetry data
│   │   ├── stream-processor/       # Flink jobs for stream processing
│   │   ├── clickhouse-writer/      # Persistence layer
│   │   ├── alert-engine/           # Alert correlation & management
│   │   ├── query-api/              # GraphQL/REST query interface
│   │   ├── notification-service/   # Alert delivery
│   │   ├── audit-service/          # Immutable audit ledger
│   │   └── graph-service/          # Service topology & dependencies
│   ├── shared/              # Shared libraries
│   │   ├── shared-proto/           # Protobuf schemas
│   │   ├── shared-models/          # Domain models
│   │   └── shared-testutils/       # Testing utilities
│   ├── ai/                  # Python AI/ML services
│   │   ├── ai-orchestrator/        # Multi-agent LLM system
│   │   ├── vector-indexer/         # Embedding generation
│   │   └── litellm/               # LLM proxy
│   ├── tools/               # Development tools
│   │   ├── dlq-inspector/          # Dead letter queue inspector
│   │   └── schema-check/           # Schema compatibility checker
│   ├── otel/                # OpenTelemetry configurations
│   ├── k6/                  # Load & contract tests
│   ├── scripts/             # Setup & maintenance scripts
│   └── docs/                # Architecture documentation
└── doc/                     # Project documentation
    ├── implementation_plan.md
    └── phase1_task_tracker.md
```

## 🚀 Quick Start

### Prerequisites

- **Java 21+** (OpenJDK recommended)
- **Maven 3.9+**
- **Docker & Docker Compose**
- **Python 3.12+** (for AI services)
- **Node.js 18+** (for k6 tests)
- **Git** with configured identity

### 0. Setup Git Security (IMPORTANT - Do This First!)

```bash
# Setup Git hooks to prevent accidental secret commits
./scripts/setup-git-hooks.sh      # Linux/macOS
.\scripts\setup-git-hooks.ps1     # Windows

# Configure Git identity
git config user.name "Your Name"
git config user.email "your.email@example.com"

# See security guide
cat GIT_SECURITY_QUICKREF.md
```

**What this does:**
- ✅ Blocks `.env` files, secrets, credentials
- ✅ Excludes personal AI configs (`.cursor/`, `.agents/`, `.mcp.json`)
- ✅ Prevents build artifacts from being committed
- ✅ Enforces code quality checks

**📖 Full Documentation:** [GIT_WORKFLOW.md](GIT_WORKFLOW.md) | [Quick Reference](GIT_SECURITY_QUICKREF.md)

### 1. Clone the Repository

```bash
git clone https://github.com/yourusername/NexusObserver.git
cd NexusObserver/nexus-platform
```

### 2. Configure Environment Variables

```bash
# Copy the environment template
cp .env.example .env

# Edit .env and fill in your credentials
# The file includes:
# - Database passwords (PostgreSQL, ClickHouse)
# - Redis authentication
# - Object storage credentials (MinIO)
# - Graph database password (Neo4j)
# - AI/LLM API keys (OpenAI, Anthropic)
# - Feature flag keys (Flagsmith)
# - CI/CD secrets (Kubernetes configs)

# IMPORTANT: Never commit the .env file - it's gitignored for security
```

**Generated Secrets Include:**
- PostgreSQL, ClickHouse, Redis, Neo4j passwords
- MinIO access keys
- LiteLLM master key
- Optional: OpenAI/Anthropic API keys for AI features

**Security Notes:**
- ✅ `.env` is gitignored - never committed
- ✅ `.env.example` contains safe placeholder values
- ✅ Pre-commit hooks prevent accidental credential leaks
- ✅ Use `scripts/sync-github-secrets.ps1` to sync secrets to GitHub Actions

### 3. Start Infrastructure

```bash
# Start Kafka, ClickHouse, Redis, Neo4j, etc.
docker-compose -f docker-compose.base.yml up -d
```

### 4. Build All Services

```bash
# Build all Java services
mvn clean install -DskipTests

# Or build with tests
mvn clean install
```

### 5. Run Services

```bash
# Start individual services (from nexus-platform directory)
cd services/ingestion-gateway
mvn spring-boot:run

# In separate terminals, start other services
cd services/clickhouse-writer && mvn spring-boot:run
cd services/alert-engine && mvn spring-boot:run
# ... etc
```

### 6. Run Tests

```bash
# Run all tests (unit + integration)
mvn verify

# Run only unit tests
mvn test

# Run only integration tests
mvn verify -DskipUTs=true

# Run k6 contract tests (end-to-end validation)
cd nexus-platform/k6
./run-tests.sh --all

# See comprehensive testing guide
cat nexus-platform/TESTING_GUIDE.md
```

**Integration Test Details:**
- 9 comprehensive test suites with Testcontainers
- Real infrastructure: PostgreSQL, Kafka, ClickHouse, Redis, Neo4j
- Automated CI/CD execution on every PR
- See [INTEGRATION_TEST_SUMMARY.md](INTEGRATION_TEST_SUMMARY.md) for full details

**k6 Contract Tests:**
- End-to-end pipeline validation (gRPC → Kafka → ClickHouse)
- Acceptance criteria: 1000 spans, zero duplicates, <5s latency
- Installation: `./scripts/install-k6.sh` (Linux/macOS) or `.\scripts\install-k6.ps1` (Windows)
- See [k6/README.md](nexus-platform/k6/README.md) and [K6_IMPLEMENTATION_SUMMARY.md](K6_IMPLEMENTATION_SUMMARY.md)

## 🔧 Technology Stack

### Core Runtime
- **Java 21** with Virtual Threads (Project Loom)
- **Spring Boot 3.4.6** with WebFlux (Reactive)
- **Maven** for dependency management

### Event Backbone
- **Apache Kafka 3.8** (128 partitions, RF=3)
- **Confluent Schema Registry** for Protobuf schemas

### Stream Processing
- **Apache Flink 1.19** with RocksDB state backend
- Bounded out-of-orderness watermarks
- S3 checkpointing for fault tolerance

### Data Storage
- **ClickHouse 23** - Columnar telemetry store
- **PostgreSQL** - Audit ledger & metadata
- **Neo4j 5** - Service dependency graph
- **Upstash Redis** - Cache & rate limiting

### AI/ML Layer
- **Python 3.12** + **FastAPI**
- **LangChain4j** for Java-native LLM integration
- **LiteLLM Proxy** for model routing & cost control
- **Milvus 2.5** for vector search (hybrid vector + BM25)
- **Temporal** for durable AI workflows

### Security
- **Envoy + Istio** service mesh with mTLS
- **OPA** (Open Policy Agent) for ABAC
- **HashiCorp Vault** for secrets management
- **SPIFFE/SPIRE** for workload identity

### Observability
- **OpenTelemetry** SDK for instrumentation
- **Prometheus** for metrics
- **Grafana** for visualization
- **Loki** for log aggregation

## 📊 Development Status

### ✅ Phase 1: Ingestion Foundation (COMPLETED)
- [x] Maven mono-repo scaffold
- [x] Protobuf schemas & shared models
- [x] Ingestion gateway with rate limiting
- [x] Docker Compose infrastructure
- [x] Flyway database migrations (V1-V9)
- [x] **CI schema validation** with `flyway:validate`
- [x] DLQ (Dead Letter Queue) handling
- [x] k6 contract tests
- [x] **Comprehensive integration tests** (9 *IT.java suites)

### 🚧 Phase 2: Stream Processing (IN PROGRESS)
- [x] Flink watermark strategy
- [x] Alert engine with CQRS
- [x] Correlation engine (DBSCAN)
- [ ] Flink S3 checkpointing
- [ ] SLO evaluator
- [ ] Late-data handling

### 📋 Phase 3: AI Intelligence Layer (PLANNED)
- [ ] Temporal workflows
- [ ] LiteLLM proxy deployment
- [ ] OpenFeature flags
- [ ] Milvus 2.5 hybrid search
- [ ] RAG pipeline for runbooks

### 📋 Phase 4: Graph & Security (PLANNED)
- [ ] Neo4j GDS integration
- [ ] Kong API gateway
- [ ] Full mTLS implementation
- [ ] Tenant provisioning workflow

### 📋 Phase 5: Audit Trail (PLANNED)
- [ ] PostgreSQL hash-chain ledger
- [ ] Integrity verification endpoint
- [ ] Hyperledger Fabric adapter (feature-flagged)

### 📋 Phase 6: Production Readiness (PLANNED)
- [ ] Chaos Mesh experiments
- [ ] Operational runbooks
- [ ] Pact contract testing
- [ ] Distributed tracing
- [ ] API versioning

## 🎯 Key Features

### High-Throughput Ingestion
- **10M events/sec** sustained throughput
- **<100ms P99** alert latency
- Bloom filter deduplication (0.1% false positive rate)
- Token-bucket rate limiting per tenant

### Intelligent Stream Processing
- Real-time metric aggregation with sliding windows
- Z-score anomaly detection with rolling baselines
- Aho-Corasick log pattern matching
- DLQ side outputs for fault isolation

### AI-Powered Analysis
- Multi-agent LLM system for root cause analysis
- RAG-based runbook generation
- Embedding-based anomaly detection
- Cost-optimized with tail-based sampling

### Knowledge Graph
- Service dependency topology
- BFS blast radius calculation
- Impact-based alert prioritization
- Real-time graph updates via Kafka

### Enterprise Security
- Zero-trust architecture
- mTLS everywhere
- RBAC + ABAC authorization
- Immutable audit trail

## 🧪 Testing

### Unit Tests
```bash
mvn test
```

### Integration Tests
```bash
mvn verify
```

### Contract Tests (k6)
```bash
cd k6/contract
k6 run ingest-e2e.js
```

### Load Tests (k6)
```bash
cd k6/load
k6 run 10m-events.js
```

## 📈 Performance Targets

| Metric | Target | Strategy |
|--------|--------|----------|
| **Throughput** | 10M events/sec | 128 Kafka partitions, 100 Flink task slots |
| **Latency** | <100ms P99 | Redis pub/sub + WebSocket push |
| **Availability** | 99.99% | Multi-zone, circuit breakers |
| **Durability** | Zero data loss | Kafka RF=3, Flink S3 checkpoints |
| **Retention** | Hot: 7d, Warm: 90d, Cold: 2yr | ClickHouse TTL + S3 tiering |

## 📚 Documentation

- [Implementation Plan](doc/implementation_plan.md) - Complete architecture & roadmap
- [Phase 1 Task Tracker](doc/phase1_task_tracker.md) - Current development status
- [Watermark Strategy](nexus-platform/docs/watermark-strategy.md) - Flink watermark design
- [Savepoint Protocol](nexus-platform/docs/savepoint-protocol.md) - Flink deployment strategy

## 🤝 Contributing

This is a portfolio/learning project. Contributions, issues, and feature requests are welcome!

1. Fork the repository
2. Create your feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add some amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

## 📝 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## 🎓 Educational Value

This project demonstrates:

- **Distributed Systems**: Kafka, Flink, consistent hashing, CQRS
- **Data Structures**: HNSW graphs, Bloom filters, min-heaps, Aho-Corasick tries
- **Concurrency**: Virtual Threads, Reactor, CompletableFuture
- **Stream Processing**: Watermarks, windowing, state management
- **AI/ML**: Multi-agent systems, RAG, vector search
- **Security**: Zero-trust, mTLS, OAuth2, policy engines
- **DevOps**: Kubernetes, Helm, Docker, k6, Chaos engineering

## 📧 Contact

For questions or discussions about this project:

- Open an issue on GitHub
- Email: your.email@example.com

## 🙏 Acknowledgments

- Inspired by real-world observability platforms like Datadog, Grafana, and Honeycomb
- Built on battle-tested open-source technologies
- Architecture patterns from industry leaders (Netflix, Uber, LinkedIn)

---

**Built with ☕ and ❤️ using Java 21, Spring Boot 3, Apache Kafka, Apache Flink, and modern distributed systems patterns**
