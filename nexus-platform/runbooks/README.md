# NexusObserver Operational Runbooks

## 📋 Overview

This directory contains **operational runbooks** that enable AI-powered self-diagnosis and provide structured troubleshooting guidance for NexusObserver platform components. These runbooks feed directly into the **Milvus vector store** for the AI investigation agent's RAG pipeline.

## 🎯 Purpose

**"The system is self-aware — it can diagnose its own failure modes."**

When incidents occur, the AI Investigation Agent:
1. Queries these runbooks via hybrid search (vector + BM25)
2. Retrieves relevant troubleshooting procedures
3. Executes diagnostic steps automatically
4. Proposes remediation actions based on documented solutions

## 📚 Available Runbooks

### Core Infrastructure
- [Kafka Troubleshooting](./kafka-troubleshooting.md) - Broker failures, replication lag, consumer group rebalancing
- [Flink Troubleshooting](./flink-troubleshooting.md) - Job failures, checkpoint issues, backpressure, state recovery
- [ClickHouse Troubleshooting](./clickhouse-troubleshooting.md) - Query performance, replication, disk space, MergeTree issues
- [PostgreSQL Troubleshooting](./postgresql-troubleshooting.md) - Connection pool exhaustion, lock contention, replication lag
- [Redis Troubleshooting](./redis-troubleshooting.md) - Memory pressure, eviction policies, sentinel failover
- [Neo4j Troubleshooting](./neo4j-troubleshooting.md) - GDS memory issues, projection failures, slow queries

### AI & Observability
- [Milvus Troubleshooting](./milvus-troubleshooting.md) - Collection issues, hybrid search failures, indexing problems
- [Temporal Troubleshooting](./temporal-troubleshooting.md) - Workflow failures, activity timeouts, retry exhaustion
- [LiteLLM Troubleshooting](./litellm-troubleshooting.md) - Model routing, rate limits, prompt caching
- [Kong Gateway Troubleshooting](./kong-gateway-troubleshooting.md) - Rate limiting, authentication failures, upstream health

### Application Services
- [Ingestion Pipeline Troubleshooting](./ingestion-troubleshooting.md) - Data loss, duplicate events, backpressure
- [Alert Engine Troubleshooting](./alert-engine-troubleshooting.md) - False positives, correlation issues, notification failures
- [Query API Troubleshooting](./query-api-troubleshooting.md) - Slow queries, tenant isolation, ClickHouse timeouts

## 🏗️ Runbook Structure

Each runbook follows a consistent format:

```markdown
# [Component] Troubleshooting

## Common Issues

### Issue: [Problem Description]

**Symptoms:**
- Observable behavior
- Error messages
- Metrics patterns

**Root Causes:**
- Potential cause 1
- Potential cause 2

**Diagnostic Steps:**
1. Check metric X
2. Inspect logs for pattern Y
3. Query database Z

**Resolution:**
1. Action 1
2. Action 2
3. Verification step

**Prevention:**
- Configuration changes
- Monitoring alerts
- Capacity planning
```

## 🔍 Using Runbooks

### Manual Investigation

```bash
# Search for specific issue
grep -r "connection pool exhausted" runbooks/

# View specific runbook
cat runbooks/postgresql-troubleshooting.md
```

### AI Agent Integration

The AI Investigation Agent automatically:
1. Vectorizes runbook content into Milvus
2. Queries relevant sections based on incident symptoms
3. Executes diagnostic commands
4. Proposes remediations from documented solutions

**Vector Indexing:**
```python
# ai/vector-indexer automatically indexes runbooks/
vectorizer.index_documents(
    source="runbooks/**/*.md",
    collection="operational_knowledge",
    embedding_model="BAAI/bge-large-en-v1.5"
)
```

**RAG Retrieval:**
```python
# ai/ai-orchestrator retrieves context
results = retriever.hybrid_search(
    query="kafka consumer lag increasing",
    vector_weight=0.7,
    bm25_weight=0.3,
    top_k=5
)
```

## 📊 Runbook Metrics

Track runbook effectiveness:

- `runbook_queries_total` - Total AI queries against runbooks
- `runbook_resolution_rate` - % of incidents resolved using runbook guidance
- `runbook_execution_duration_seconds` - Time to execute diagnostic steps
- `runbook_false_positives_total` - Runbook suggested but didn't apply

## ✅ Maintenance

### Adding New Runbooks

1. Create markdown file following naming convention: `[component]-troubleshooting.md`
2. Use consistent structure (see template above)
3. Include real error messages and metrics patterns
4. Provide executable diagnostic commands
5. Document resolution steps with verification
6. Update this README with new entry

### Updating Existing Runbooks

1. Add new issues as they're discovered in production
2. Refine diagnostic steps based on incident post-mortems
3. Update metrics patterns as thresholds change
4. Add prevention strategies from RCA findings

### Testing Runbooks

```bash
# Validate markdown syntax
markdownlint runbooks/

# Test diagnostic commands
./scripts/test-runbook-commands.sh kafka-troubleshooting.md

# Verify AI retrieval
./scripts/test-runbook-rag.sh "kafka consumer lag"
```

## 🚀 Quick Start

### For Operators

```bash
# Search for relevant runbook
./scripts/search-runbooks.sh "high memory usage"

# Follow diagnostic steps for specific component
less runbooks/flink-troubleshooting.md
```

### For AI Agent

Runbooks are automatically indexed into Milvus on startup:
```bash
# Verify runbook indexing
curl http://localhost:9091/api/v1/collections/operational_knowledge/stats

# Test RAG retrieval
curl -X POST http://localhost:8090/api/v1/investigate \
  -d '{"symptoms": ["kafka consumer lag", "high CPU"], "tenant": "acme-corp"}'
```

## 📝 Contributing

When adding runbooks:
- **Be specific**: Include actual error messages, not generic descriptions
- **Be actionable**: Every diagnostic step should be executable
- **Be verified**: Test resolution steps in staging before documenting
- **Be preventive**: Always include monitoring and prevention sections

## 🔗 Related Documentation

- [AI Investigation Workflows](../ai/ai-orchestrator/README.md)
- [Milvus Hybrid Search](../ai/ai-orchestrator/README.md#hybrid-search)
- [Incident Response Process](../docs/incident-response.md)
- [Monitoring & Alerting](../docs/monitoring.md)

---

**Last Updated:** 2026-07-19  
**Maintainer:** Platform Team  
**Feedback:** Use GitHub issues or #nexus-ops Slack channel
