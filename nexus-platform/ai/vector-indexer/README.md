# Vector Indexer Service

## Overview

The **Vector Indexer** is a sampling-aware service that embeds anomalous spans into Milvus for hybrid RAG retrieval. It filters low-value spans to control embedding costs while ensuring high-value incidents (errors, anomalies) are always indexed.

**Key Feature**: Cost-aware indexing with 90%+ span reduction while maintaining 100% error/anomaly coverage.

## Architecture

```
┌─────────────────────────────────────────────────────────┐
│ Kafka: anomaly.scored                                   │
└────────────────┬────────────────────────────────────────┘
                 │
                 ↓
┌─────────────────────────────────────────────────────────┐
│ VectorIndexerConsumer                                   │
│                                                         │
│  1. Decode anomaly event (JSON/Protobuf)               │
│  2. Extract sampling decision from attributes          │
│  3. Filter: sampling_decision == "RECORD_AND_SAMPLE"   │
│  4. Filter: High-value check                           │
│     - status_code == ERROR                             │
│     - anomaly_score >= slow_zscore_threshold (3.0)     │
│     - error_message contains "slow"                    │
│  5. Embed text via LiteLLM proxy                       │
│  6. Cache embedding in Redis (SHA256 key)             │
│  7. Upsert to Milvus with tenant partition            │
└────────────────┬────────────────────────────────────────┘
                 │
                 ↓
┌─────────────────────────────────────────────────────────┐
│ Milvus: span_embeddings collection                      │
│ - Dense HNSW index (COSINE)                            │
│ - Sparse BM25 index (inverted)                         │
│ - Tenant partitioning                                  │
└─────────────────────────────────────────────────────────┘
```

## Sampling Strategy

### Cost Reduction

**Problem**: Embedding all spans costs $10k+/month at scale.

**Solution**: Multi-stage filtering with sampling awareness.

#### Stage 1: OTel Sampling Decision
```
sampling_decision attribute values:
- RECORD_AND_SAMPLE: High-value span (embed it)
- RECORD_ONLY: Stored but not embedded
- DROP: Not stored or embedded
```

Source: OpenTelemetry SDK sampling configuration.

#### Stage 2: High-Value Filter
```python
def is_high_value(candidate, slow_zscore_threshold=3.0):
    # Always embed errors
    if candidate.status_code == "ERROR":
        return True
    
    # Always embed anomalies
    if candidate.anomaly_score >= slow_zscore_threshold:
        return True
    
    # Embed slow spans (heuristic)
    if "slow" in candidate.error_message.lower():
        return True
    
    return False
```

#### Stage 3: Embedding Cache
Redis cache prevents re-embedding identical error messages:
```python
normalized = " ".join(text.split())
cache_key = f"prompt-cache:embedding:{model}:{sha256(normalized)}"
```

### Reduction Metrics

Target: **90% span reduction** while maintaining **100% error/anomaly coverage**.

Exposed via `/cost-validation` endpoint:
```json
{
  "spans_seen": 1000000,
  "embedded": 95000,
  "skipped_unsampled": 850000,
  "skipped_low_value": 55000,
  "decode_errors": 0,
  "reduction_rate": 0.905,
  "target_met": true
}
```

## Milvus Collection Schema

```python
schema = client.create_schema(auto_id=False, enable_dynamic_field=True)
schema.add_field("span_id", DataType.VARCHAR, is_primary=True, max_length=128)
schema.add_field("tenant_id", DataType.VARCHAR, max_length=128, is_partition_key=True)
schema.add_field("service_name", DataType.VARCHAR, max_length=256)
schema.add_field("error_message", DataType.VARCHAR, max_length=8192, enable_analyzer=True)
schema.add_field("embedding", DataType.FLOAT_VECTOR, dim=768)
schema.add_field("sparse_embedding", DataType.SPARSE_FLOAT_VECTOR)

# BM25 function for sparse embeddings
schema.add_function(
    Function(
        name="error_message_bm25",
        input_field_names=["error_message"],
        output_field_names=["sparse_embedding"],
        function_type=FunctionType.BM25,
    )
)

# Indexes
index_params.add_index(
    field_name="embedding",
    index_type="HNSW",
    metric_type="COSINE",
    params={"M": 16, "efConstruction": 128},
)
index_params.add_index(
    field_name="sparse_embedding",
    index_type="SPARSE_INVERTED_INDEX",
    metric_type="BM25",
)
```

**Dynamic fields** (stored but not indexed):
- `duration_nanos`
- `status_code`
- `anomaly_score`
- `sampling_decision`
- `attributes` (dict)
- `resource_attributes` (dict)

## Configuration

### Environment Variables

```bash
# Kafka
VECTOR_INDEXER_KAFKA_BOOTSTRAP_SERVERS=localhost:9092
VECTOR_INDEXER_SCHEMA_REGISTRY_URL=http://localhost:8081
VECTOR_INDEXER_ANOMALY_SCORED_TOPIC=anomaly.scored
VECTOR_INDEXER_CONSUMER_GROUP=vector-indexer

# LiteLLM Proxy
VECTOR_INDEXER_LITELLM_BASE_URL=http://localhost:4000
VECTOR_INDEXER_LITELLM_API_KEY=sk-nexus-dev

# Milvus
VECTOR_INDEXER_MILVUS_URI=http://localhost:19530
VECTOR_INDEXER_MILVUS_COLLECTION=span_embeddings

# Redis
VECTOR_INDEXER_REDIS_URL=redis://localhost:6379/1

# Embeddings
VECTOR_INDEXER_EMBEDDING_MODEL=text-embedding-3-small
VECTOR_INDEXER_EMBEDDING_DIMENSIONS=768
VECTOR_INDEXER_PROMPT_CACHE_TTL_SECONDS=3600

# Cost Control
VECTOR_INDEXER_SLOW_ZSCORE_THRESHOLD=3.0
VECTOR_INDEXER_REDUCTION_TARGET=0.90
```

## API Endpoints

### GET /health

Health check.

**Response:**
```json
{
  "status": "ok",
  "service": "vector-indexer"
}
```

### GET /cost-validation

Span reduction metrics.

**Response:**
```json
{
  "spans_seen": 1000000,
  "embedded": 95000,
  "skipped_unsampled": 850000,
  "skipped_low_value": 55000,
  "decode_errors": 0,
  "reduction_rate": 0.905,
  "target_met": true
}
```

### POST /tenants/{tenant_id}/partition

Pre-create Milvus partition for tenant (optional, auto-created on first insert).

**Response:**
```json
{
  "status": "ok",
  "tenantId": "acme-corp"
}
```

## Deployment

### Docker Compose

```bash
docker-compose up -d vector-indexer
```

### Kubernetes

```bash
kubectl apply -f k8s/vector-indexer-deployment.yaml
```

### Development

```bash
cd ai/vector-indexer
pip install -e .
uvicorn app.main:app --reload --port 8080
```

## Monitoring

### Metrics

Exposed via `/cost-validation`:
- `spans_seen`: Total spans consumed from Kafka
- `embedded`: Spans successfully embedded and inserted
- `skipped_unsampled`: Filtered by sampling decision
- `skipped_low_value`: Filtered by high-value check
- `decode_errors`: Protobuf/JSON decode failures
- `reduction_rate`: (spans_seen - embedded) / spans_seen
- `target_met`: reduction_rate >= reduction_target

### Logs

Structured logs with:
- `span_id`
- `tenant_id`
- `service_name`
- `sampling_decision`
- `anomaly_score`
- `embedding_cache_hit`
- `milvus_upsert_duration_ms`

## Troubleshooting

### High Embedding Costs

**Symptom**: Reduction rate <90%.

**Check**:
```bash
curl http://localhost:8090/cost-validation
```

**Fixes**:
- Increase `SLOW_ZSCORE_THRESHOLD` (default 3.0 → 4.0)
- Adjust OTel sampling rate (upstream)
- Review high-value filter logic

### Milvus Insert Errors

**Symptom**: `embedded` count not increasing.

**Check**:
```bash
# Milvus health
curl http://localhost:9091/healthz

# Collection exists
curl -X POST http://localhost:19530/v1/vector/collections/describe \
  -H "Content-Type: application/json" \
  -d '{"collectionName": "span_embeddings"}'
```

**Fix**:
```python
# Bootstrap collection
from app.milvus_client import SpanEmbeddingStore
store = SpanEmbeddingStore()
store.ensure_collection()
```

### Embedding Cache Misses

**Symptom**: Same error message embedded multiple times.

**Cause**: Text normalization inconsistency.

**Fix**: `ProxyEmbedder` already normalizes via `" ".join(text.split())`.

## Testing

### Unit Tests

```bash
pytest tests/
```

### Integration Tests

```bash
# Start dependencies
docker-compose up -d kafka milvus-standalone litellm-proxy redis

# Run tests
pytest tests/integration/
```

### Manual Testing

```bash
# Produce test anomaly
kafka-console-producer --bootstrap-server localhost:9092 --topic anomaly.scored < test-data/anomaly.json

# Check Milvus
curl -X POST http://localhost:19530/v1/vector/query \
  -H "Content-Type: application/json" \
  -d '{"collectionName": "span_embeddings", "filter": "tenant_id == \"test-tenant\"", "limit": 10}'

# Check metrics
curl http://localhost:8090/cost-validation
```

## Status

✅ **COMPLETE** - All Phase 3 deliverables implemented.

**Key Features**:
- Sampling-aware filtering (90%+ reduction)
- High-value span detection (errors, anomalies)
- Embedding cache (Redis, SHA256-keyed)
- Milvus hybrid schema (dense + sparse)
- Tenant partitioning
- Protobuf + JSON support
- Cost validation endpoint

**Next Steps**:
- Production deployment
- Grafana dashboards for cost metrics
- Alert rules for reduction_rate <90%
- A/B testing for high-value filters
