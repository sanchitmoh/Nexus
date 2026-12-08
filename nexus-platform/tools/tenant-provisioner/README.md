# Tenant Provisioner

## Overview

Automated tenant onboarding system that provisions resources across all NexusObserver services.

## Features

- **Multi-system provisioning**: Kafka topics, ClickHouse tables, Postgres schemas, Milvus collections
- **Idempotent operations**: Safe to run multiple times
- **Rollback support**: Automatic cleanup on failure
- **Audit logging**: All provisioning actions logged
- **Validation**: Health checks after provisioning

## Architecture

```
┌─────────────────┐
│ Provisioning    │
│ API             │
└────────┬────────┘
         │
         ├─> Kafka (Create topics with tenant prefix)
         ├─> ClickHouse (Create tenant tables and materialized views)
         ├─> Postgres (Create tenant schema and IAM user)
         ├─> Milvus (Create tenant collection)
         ├─> Flagsmith (Create tenant environment)
         └─> Neo4j (Create tenant graph namespace)
```

## Usage

### REST API

```bash
# Provision new tenant
curl -X POST http://localhost:8090/api/v1/tenants \
  -H "Content-Type: application/json" \
  -d '{
    "tenantId": "acme-corp",
    "name": "ACME Corporation",
    "plan": "enterprise",
    "config": {
      "retentionDays": 365,
      "maxEventsPerSecond": 10000,
      "enableAI": true
    }
  }'

# Response
{
  "tenantId": "acme-corp",
  "status": "PROVISIONED",
  "resources": {
    "kafka": {
      "topics": ["acme-corp.events.raw", "acme-corp.events.processed"],
      "status": "CREATED"
    },
    "clickhouse": {
      "database": "nexus",
      "table": "events_acme_corp",
      "status": "CREATED"
    },
    "postgres": {
      "schema": "tenant_acme_corp",
      "user": "acme_corp_app",
      "status": "CREATED"
    },
    "milvus": {
      "collection": "acme_corp_embeddings",
      "status": "CREATED"
    }
  },
  "provisionedAt": "2026-07-20T10:00:00Z"
}
```

### CLI

```bash
# Provision tenant
./tenant-provisioner provision \
  --tenant-id acme-corp \
  --name "ACME Corporation" \
  --plan enterprise \
  --retention-days 365

# Deprovision tenant (with confirmation)
./tenant-provisioner deprovision \
  --tenant-id acme-corp \
  --confirm

# List tenants
./tenant-provisioner list

# Validate tenant resources
./tenant-provisioner validate --tenant-id acme-corp
```

### Terraform Module

```hcl
module "nexus_tenant" {
  source = "./modules/nexus-tenant"
  
  tenant_id       = "acme-corp"
  tenant_name     = "ACME Corporation"
  plan            = "enterprise"
  retention_days  = 365
  max_events_per_second = 10000
  enable_ai       = true
}

output "tenant_api_key" {
  value     = module.nexus_tenant.api_key
  sensitive = true
}
```

## Provisioning Steps

### 1. Kafka Topics

```bash
# Raw events topic
kafka-topics --create \
  --topic acme-corp.events.raw \
  --partitions 128 \
  --replication-factor 3 \
  --config retention.ms=31536000000 \
  --config compression.type=lz4

# Processed events topic
kafka-topics --create \
  --topic acme-corp.events.processed \
  --partitions 128 \
  --replication-factor 3

# Alerts topic
kafka-topics --create \
  --topic acme-corp.alerts \
  --partitions 32 \
  --replication-factor 3
```

### 2. ClickHouse Tables

```sql
-- Create tenant-specific table
CREATE TABLE IF NOT EXISTS nexus.events_acme_corp ON CLUSTER '{cluster}'
(
    event_id String,
    tenant_id String DEFAULT 'acme-corp',
    event_time DateTime64(3, 'UTC'),
    event_type LowCardinality(String),
    severity LowCardinality(String),
    source_system LowCardinality(String),
    payload String,
    tags Map(String, String),
    created_at DateTime64(3, 'UTC') DEFAULT now64(3)
)
ENGINE = ReplicatedMergeTree('/clickhouse/tables/{shard}/events_acme_corp', '{replica}')
PARTITION BY toYYYYMM(event_time)
ORDER BY (tenant_id, event_time, event_type)
TTL event_time + INTERVAL 365 DAY DELETE
SETTINGS index_granularity = 8192;

-- Create distributed table
CREATE TABLE IF NOT EXISTS nexus.events_acme_corp_dist ON CLUSTER '{cluster}' AS nexus.events_acme_corp
ENGINE = Distributed('{cluster}', nexus, events_acme_corp, rand());

-- Create materialized view for event type aggregations
CREATE MATERIALIZED VIEW IF NOT EXISTS nexus.mv_event_type_hourly_acme_corp ON CLUSTER '{cluster}'
ENGINE = SummingMergeTree()
PARTITION BY toYYYYMM(event_hour)
ORDER BY (tenant_id, event_hour, event_type)
AS SELECT
    tenant_id,
    toStartOfHour(event_time) AS event_hour,
    event_type,
    count() AS event_count,
    uniq(event_id) AS unique_events
FROM nexus.events_acme_corp
GROUP BY tenant_id, event_hour, event_type;
```

### 3. PostgreSQL Schema

```sql
-- Create schema
CREATE SCHEMA IF NOT EXISTS tenant_acme_corp;

-- Create IAM user
CREATE USER acme_corp_app WITH PASSWORD '<generated>';
GRANT USAGE ON SCHEMA tenant_acme_corp TO acme_corp_app;

-- Create tenant configuration table
CREATE TABLE tenant_acme_corp.config (
    key VARCHAR(255) PRIMARY KEY,
    value JSONB NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Create alert rules table
CREATE TABLE tenant_acme_corp.alert_rules (
    rule_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    condition JSONB NOT NULL,
    actions JSONB NOT NULL,
    enabled BOOLEAN DEFAULT true,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Grant permissions
GRANT ALL ON ALL TABLES IN SCHEMA tenant_acme_corp TO acme_corp_app;
```

### 4. Milvus Collection

```python
from pymilvus import Collection, CollectionSchema, FieldSchema, DataType

# Define schema
fields = [
    FieldSchema(name="id", dtype=DataType.VARCHAR, max_length=128, is_primary=True),
    FieldSchema(name="tenant_id", dtype=DataType.VARCHAR, max_length=64),
    FieldSchema(name="event_id", dtype=DataType.VARCHAR, max_length=128),
    FieldSchema(name="embedding", dtype=DataType.FLOAT_VECTOR, dim=1536),
    FieldSchema(name="event_type", dtype=DataType.VARCHAR, max_length=128),
    FieldSchema(name="timestamp", dtype=DataType.INT64),
]

schema = CollectionSchema(fields, description="Event embeddings for acme-corp")

# Create collection
collection = Collection(name="acme_corp_embeddings", schema=schema)

# Create index
index_params = {
    "metric_type": "COSINE",
    "index_type": "IVF_FLAT",
    "params": {"nlist": 1024}
}
collection.create_index(field_name="embedding", index_params=index_params)
```

### 5. Flagsmith Environment

```bash
curl -X POST https://flagsmith.nexusobserver.com/api/v1/environments/ \
  -H "Authorization: Token $FLAGSMITH_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "acme-corp",
    "project": "nexus-platform"
  }'
```

### 6. Neo4j Graph Namespace

```cypher
// Create tenant node
CREATE (t:Tenant {
    tenantId: 'acme-corp',
    name: 'ACME Corporation',
    provisionedAt: datetime()
})

// Create index for tenant queries
CREATE INDEX tenant_id_index IF NOT EXISTS FOR (t:Tenant) ON (t.tenantId);
```

## Validation

After provisioning, validate all resources:

```bash
./tenant-provisioner validate --tenant-id acme-corp

# Output:
✓ Kafka topics exist: acme-corp.events.raw, acme-corp.events.processed
✓ ClickHouse table exists: events_acme_corp
✓ Postgres schema exists: tenant_acme_corp
✓ Milvus collection exists: acme_corp_embeddings
✓ Flagsmith environment exists: acme-corp
✓ Neo4j tenant node exists: acme-corp
```

## Rollback

If provisioning fails, automatic rollback occurs:

```
[2026-07-20 10:00:00] INFO: Provisioning tenant acme-corp
[2026-07-20 10:00:05] INFO: Created Kafka topics
[2026-07-20 10:00:10] INFO: Created ClickHouse table
[2026-07-20 10:00:15] ERROR: Failed to create Postgres schema: connection timeout
[2026-07-20 10:00:16] INFO: Rolling back: Deleting ClickHouse table
[2026-07-20 10:00:18] INFO: Rolling back: Deleting Kafka topics
[2026-07-20 10:00:20] ERROR: Provisioning failed and rolled back
```

## Configuration

`config/provisioner.yaml`:

```yaml
provisioner:
  dryRun: false
  parallel: true
  rollbackOnFailure: true
  validationEnabled: true
  
  kafka:
    bootstrapServers: kafka:9092
    defaultPartitions: 128
    defaultReplicationFactor: 3
    
  clickhouse:
    host: clickhouse
    port: 9000
    cluster: nexus_cluster
    
  postgres:
    host: postgres
    port: 5432
    database: nexus
    adminUser: postgres
    
  milvus:
    uri: http://milvus:19530
    
  neo4j:
    uri: bolt://neo4j:7687
    
  flagsmith:
    apiUrl: http://flagsmith:8000/api/v1

plans:
  free:
    retentionDays: 7
    maxEventsPerSecond: 100
    kafkaPartitions: 12
    enableAI: false
    
  pro:
    retentionDays: 90
    maxEventsPerSecond: 1000
    kafkaPartitions: 64
    enableAI: true
    
  enterprise:
    retentionDays: 365
    maxEventsPerSecond: 10000
    kafkaPartitions: 128
    enableAI: true
```

## Monitoring

### Prometheus Metrics

```
# Provisioning duration
tenant_provisioning_duration_seconds{tenant_id="acme-corp"} 15.3

# Provisioning status
tenant_provisioning_status{tenant_id="acme-corp",status="success"} 1

# Resource counts
tenant_resources_total{tenant_id="acme-corp",resource_type="kafka_topic"} 3
tenant_resources_total{tenant_id="acme-corp",resource_type="clickhouse_table"} 1
```

### Audit Log

All provisioning actions are logged to `audit.log`:

```json
{
  "timestamp": "2026-07-20T10:00:00Z",
  "action": "provision_tenant",
  "tenantId": "acme-corp",
  "actor": "admin@nexusobserver.com",
  "resources": {
    "kafka": ["acme-corp.events.raw"],
    "clickhouse": ["events_acme_corp"],
    "postgres": ["tenant_acme_corp"]
  },
  "status": "SUCCESS",
  "duration_ms": 15320
}
```

## Development

### Building

```bash
cd tools/tenant-provisioner
mvn clean package

# Run locally
java -jar target/tenant-provisioner-1.0.0.jar
```

### Testing

```bash
# Unit tests
mvn test

# Integration tests (requires docker-compose)
mvn verify -P integration-tests
```

## References

- [Multi-tenancy Best Practices](https://docs.confluent.io/platform/current/multi-dc-deployments/multi-tenancy.html)
- [ClickHouse Multi-tenancy](https://clickhouse.com/docs/en/development/architecture#multi-tenancy)
