# Pact Contract Tests for NexusObserver

## Overview

This directory contains consumer-driven contract tests using [Pact](https://docs.pact.io/). Pact ensures that microservices can communicate correctly by verifying contracts between consumers and providers.

## Architecture

```
┌─────────────────┐                  ┌──────────────────┐
│ Query API       │ ──── Pact ────> │ ClickHouse       │
│ (Consumer)      │                  │ (Provider)       │
└─────────────────┘                  └──────────────────┘

┌─────────────────┐                  ┌──────────────────┐
│ Ingestion GW    │ ──── Pact ────> │ Kafka            │
│ (Consumer)      │                  │ (Provider)       │
└─────────────────┘                  └──────────────────┘

┌─────────────────┐                  ┌──────────────────┐
│ Vector Indexer  │ ──── Pact ────> │ Milvus           │
│ (Consumer)      │                  │ (Provider)       │
└─────────────────┘                  └──────────────────┘
```

## Directory Structure

```
pacts/
├── README.md
├── pacts/                     # Generated pact files
│   ├── query-api-clickhouse.json
│   ├── ingestion-gateway-kafka.json
│   └── vector-indexer-milvus.json
├── consumers/                 # Consumer tests
│   ├── query-api/
│   │   ├── pom.xml
│   │   └── src/test/java/...
│   ├── ingestion-gateway/
│   │   ├── pom.xml
│   │   └── src/test/java/...
│   └── vector-indexer/
│       ├── pom.xml
│       └── src/test/java/...
├── providers/                 # Provider verification
│   ├── clickhouse/
│   ├── kafka/
│   └── milvus/
└── scripts/
    ├── run-consumer-tests.sh
    ├── run-provider-tests.sh
    └── publish-pacts.sh
```

## Consumer Tests

Consumer tests define the expected behavior of a provider from the consumer's perspective.

### Query API → ClickHouse

**Contract**: Query API expects to read processed events from ClickHouse

```java
@Pact(consumer = "query-api", provider = "clickhouse")
public RequestResponsePact clickhouseQueryContract(PactDslWithProvider builder) {
    return builder
        .given("events exist for tenant")
        .uponReceiving("a request for recent events")
        .path("/api/v1/events")
        .method("GET")
        .query("tenant_id=tenant-123&limit=10")
        .willRespondWith()
        .status(200)
        .body(new PactDslJsonArray()
            .object()
                .stringType("event_id")
                .stringType("tenant_id", "tenant-123")
                .timestamp("event_time", "yyyy-MM-dd'T'HH:mm:ss'Z'")
                .stringType("event_type")
            .closeObject()
        )
        .toPact();
}
```

### Ingestion Gateway → Kafka

**Contract**: Ingestion Gateway produces events to Kafka topic

```java
@Pact(consumer = "ingestion-gateway", provider = "kafka")
public MessagePact kafkaPublishContract(MessagePactBuilder builder) {
    return builder
        .given("kafka topic exists")
        .expectsToReceive("event message")
        .withContent(new PactDslJsonBody()
            .stringType("event_id")
            .stringType("tenant_id")
            .timestamp("event_time")
            .object("payload")
        )
        .toPact();
}
```

### Vector Indexer → Milvus

**Contract**: Vector Indexer inserts embeddings into Milvus

```java
@Pact(consumer = "vector-indexer", provider = "milvus")
public RequestResponsePact milvusInsertContract(PactDslWithProvider builder) {
    return builder
        .given("collection exists")
        .uponReceiving("insert embedding request")
        .path("/v1/vector/insert")
        .method("POST")
        .body(new PactDslJsonBody()
            .stringType("collection_name", "events")
            .array("vectors")
                .object()
                    .stringType("id")
                    .array("vector").numberType().closeArray()
                .closeObject()
            .closeArray()
        )
        .willRespondWith()
        .status(200)
        .body(new PactDslJsonBody()
            .array("ids").stringType().closeArray()
        )
        .toPact();
}
```

## Provider Verification

Provider tests verify that providers satisfy the contracts published by consumers.

### ClickHouse Provider Verification

```java
@Provider("clickhouse")
@PactFolder("../pacts")
public class ClickHouseProviderTest {
    
    @TestTarget
    public final Target target = new HttpTarget(8123);
    
    @State("events exist for tenant")
    public void eventsExistForTenant() {
        // Seed ClickHouse with test data
        clickhouseTestClient.execute(
            "INSERT INTO events (event_id, tenant_id, event_time, event_type) VALUES " +
            "('evt-1', 'tenant-123', now(), 'test.event')"
        );
    }
}
```

## Running Tests

### Run Consumer Tests

```bash
# Run all consumer tests and generate pact files
cd consumers/query-api
mvn clean test

cd ../ingestion-gateway
mvn clean test

cd ../vector-indexer
mvn clean test

# Generated pact files will be in pacts/ directory
```

### Publish Pacts to Broker

```bash
# Publish to Pact Broker (optional)
./scripts/publish-pacts.sh

# Or publish to local directory
cp consumers/*/target/pacts/*.json pacts/
```

### Run Provider Verification

```bash
# Verify ClickHouse satisfies contracts
cd providers/clickhouse
mvn clean verify -Dpact.verifier.publishResults=true

# Verify Kafka satisfies contracts
cd ../kafka
mvn clean verify

# Verify Milvus satisfies contracts
cd ../milvus
mvn clean verify
```

## CI/CD Integration

### GitHub Actions Workflow

```yaml
name: Pact Contract Tests

on:
  pull_request:
    branches: [main]

jobs:
  consumer-tests:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v3
      - name: Run consumer tests
        run: ./scripts/run-consumer-tests.sh
      - name: Publish pacts
        run: ./scripts/publish-pacts.sh
        env:
          PACT_BROKER_BASE_URL: ${{ secrets.PACT_BROKER_URL }}
          PACT_BROKER_TOKEN: ${{ secrets.PACT_BROKER_TOKEN }}

  provider-tests:
    needs: consumer-tests
    runs-on: ubuntu-latest
    strategy:
      matrix:
        provider: [clickhouse, kafka, milvus]
    steps:
      - uses: actions/checkout@v3
      - name: Start provider
        run: docker-compose up -d ${{ matrix.provider }}
      - name: Verify provider
        run: cd providers/${{ matrix.provider }} && mvn verify
```

## Contract Evolution

### Breaking Changes

When a provider makes a breaking change:
1. Consumer tests will fail when run against new provider version
2. Use Pact's `can-i-deploy` tool to check if it's safe to deploy
3. Coordinate with consumers to update contracts

```bash
# Check if provider can be deployed
pact-broker can-i-deploy \
  --pacticipant clickhouse \
  --version 1.2.0 \
  --to-environment production
```

### Non-Breaking Changes

Providers can safely add new fields without breaking consumers (Pact allows this).

## Best Practices

1. **Use State Handlers**: Prepare provider state for each interaction
2. **Keep Contracts Small**: Test one interaction at a time
3. **Version Providers**: Tag provider versions when publishing verification results
4. **Pact Broker**: Use Pact Broker for contract sharing (optional but recommended)
5. **CI Integration**: Run consumer tests on every PR, provider verification on deploy

## Debugging

### View Generated Contracts

```bash
cat pacts/query-api-clickhouse.json | jq
```

### Enable Verbose Logging

```java
@PactTestFor(pactMethod = "clickhouseQueryContract", port = "8123")
@Test
public void testClickhouseContract(MockServer mockServer) {
    System.setProperty("pact.showStacktrace", "true");
    System.setProperty("pact.verifier.logLevel", "DEBUG");
    // Test code
}
```

## References

- [Pact Documentation](https://docs.pact.io/)
- [Pact JVM](https://github.com/pact-foundation/pact-jvm)
- [Consumer-Driven Contracts](https://martinfowler.com/articles/consumerDrivenContracts.html)
