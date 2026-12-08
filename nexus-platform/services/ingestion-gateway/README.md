# Ingestion Gateway Service

## 📋 Overview

The **Ingestion Gateway** is the entry point for all telemetry data in the NexusObserver platform. It receives OpenTelemetry-compliant traces, metrics, and logs via gRPC, applies rate limiting and deduplication, and routes events to appropriate Kafka topics based on tenant and signal type.

## 🎯 Responsibilities

- **Protocol Handling**: Receives normalized OTel telemetry via gRPC (OTLP protocol)
- **Rate Limiting**: Token-bucket rate limiting per tenant using Redis Lua scripts
- **Deduplication**: Rotating dual Bloom filter to detect and drop duplicate spans
- **Routing**: Consistent hash-based routing to Kafka partitions by tenant
- **DLQ Publishing**: Routes malformed/rejected events to Dead Letter Queue topics
- **Backpressure**: Applies reactive backpressure to prevent system overload

## 🏗️ Architecture

```
┌──────────────┐
│ OTel         │
│ Collectors   │
└──────┬───────┘
       │ gRPC (OTLP)
       ↓
┌──────────────────────────────────────┐
│  Ingestion Gateway                   │
│  ┌────────────────────────────────┐  │
│  │ TelemetryIngestionService      │  │
│  │ (gRPC Server)                  │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ Rate Limiter (Redis Lua)       │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ Bloom Filter Deduplicator      │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ Consistent Hash Router         │  │
│  └─────────────┬──────────────────┘  │
│                ↓                      │
│  ┌────────────────────────────────┐  │
│  │ Kafka Producer                 │  │
│  │ (Schema Registry)              │  │
│  └────────────────────────────────┘  │
└──────────────┬───────────────────────┘
               ↓
       ┌───────────────┐
       │ Kafka Topics  │
       │ - raw.traces  │
       │ - raw.metrics │
       │ - raw.logs    │
       └───────────────┘
```

## 🔧 Technology Stack

- **Java 21** with Virtual Threads for high concurrency
- **Spring Boot 3.4.6** with WebFlux (reactive)
- **gRPC 1.69.0** for OTel ingestion
- **Protobuf 4.29.3** for message serialization
- **Kafka 3.8** with Schema Registry integration
- **Redis (Jedis 5.2.0)** for rate limiting & Bloom filter storage
- **Guava 33.4.0** for Bloom filter implementation

## 📁 Project Structure

```
ingestion-gateway/
├── src/main/java/com/nexus/ingestion/
│   ├── IngestionGatewayApplication.java      # Spring Boot entry point
│   ├── config/
│   │   ├── GrpcServerConfig.java             # gRPC server configuration
│   │   ├── IngestionGatewayConfig.java       # Beans: Kafka, Redis, etc.
│   │   └── NexusIngestionProperties.java     # Configuration properties
│   ├── grpc/
│   │   └── TelemetryIngestionService.java    # gRPC service implementation
│   ├── processor/
│   │   └── TelemetryIngestionProcessor.java  # Core ingestion logic
│   ├── rate/
│   │   └── RedisLuaRateLimiter.java          # Token bucket rate limiter
│   ├── dedupe/
│   │   └── RotatingBloomFilterDeduplicator.java  # Dual Bloom filter
│   ├── routing/
│   │   └── ConsistentHashRouter.java         # Kafka partition router
│   └── kafka/
│       ├── TelemetryPublisher.java           # Kafka producer for telemetry
│       └── DlqPublisher.java                 # Kafka producer for DLQ
├── src/main/resources/
│   └── application.yml                        # Service configuration
└── pom.xml
```

## ⚙️ Configuration

### application.yml

```yaml
nexus:
  ingestion:
    grpc:
      port: 9090
      max-inbound-message-size: 4MB
    
    redis:
      host: localhost
      port: 6379
      pool:
        max-total: 128
        max-idle: 32
    
    rate-limit:
      default-tenant-rps: 10000
      token-refill-period-ms: 100
      burst-capacity-multiplier: 1.2
    
    bloom:
      expected-insertions: 10000000
      false-positive-rate: 0.001
      rotation-schedule: "0 0 * * *"  # Midnight daily
    
    kafka:
      bootstrap-servers: localhost:9092
      schema-registry-url: http://localhost:8081
      partition-count: 128
```

## 🚀 Running the Service

### Standalone

```bash
cd nexus-platform/services/ingestion-gateway
mvn spring-boot:run
```

### With Docker

```bash
docker build -t nexus/ingestion-gateway:latest .
docker run -p 9090:9090 nexus/ingestion-gateway:latest
```

### Configuration via Environment Variables

```bash
NEXUS_INGESTION_GRPC_PORT=9090 \
NEXUS_INGESTION_REDIS_HOST=redis-cluster \
NEXUS_INGESTION_KAFKA_BOOTSTRAP_SERVERS=kafka:9092 \
mvn spring-boot:run
```

## 🔑 Key Components

### 1. gRPC Service (`TelemetryIngestionService`)

Implements the OTel OTLP protocol for receiving traces, metrics, and logs:

```java
@Override
public void exportTraces(ExportTraceServiceRequest request, 
                        StreamObserver<ExportTraceServiceResponse> responseObserver) {
    ingestionProcessor.processTraces(request.getResourceSpansList())
        .subscribe(
            result -> {
                responseObserver.onNext(ExportTraceServiceResponse.getDefaultInstance());
                responseObserver.onCompleted();
            },
            error -> responseObserver.onError(error)
        );
}
```

### 2. Rate Limiter (`RedisLuaRateLimiter`)

Token bucket algorithm implemented in Redis Lua for atomic operations:

- **Default limit**: 10,000 requests/sec per tenant
- **Burst capacity**: 1.2× normal rate
- **Refill period**: 100ms
- **Rejection**: Returns gRPC `RESOURCE_EXHAUSTED` error

### 3. Bloom Filter Deduplicator (`RotatingBloomFilterDeduplicator`)

Dual rotating Bloom filters for span deduplication:

- **Primary filter**: Active deduplication
- **Secondary filter**: Previous rotation (for overlap period)
- **Rotation**: Daily at midnight (configurable)
- **False positive rate**: 0.1%
- **Capacity**: 10M insertions

### 4. Consistent Hash Router (`ConsistentHashRouter`)

Routes events to Kafka partitions based on tenant ID:

```java
public RoutingDecision route(TelemetryEvent event) {
    String routingKey = event.tenantId();
    int partition = Math.abs(routingKey.hashCode()) % partitionCount;
    String topic = topicForSignal(event.signal());
    return new RoutingDecision(topic, partition, routingKey);
}
```

## 📊 Metrics & Monitoring

The service exposes Prometheus metrics:

- `ingestion_requests_total` - Total ingestion requests by signal type
- `ingestion_rate_limited_total` - Rate-limited requests by tenant
- `ingestion_duplicates_total` - Duplicate spans detected
- `ingestion_dlq_published_total` - Events sent to DLQ
- `ingestion_processing_duration_seconds` - Processing latency histogram
- `bloom_filter_size_bytes` - Current Bloom filter memory usage

## 🧪 Testing

### Unit Tests

```bash
mvn test
```

### Integration Tests

```bash
mvn verify
```

Key test classes:
- `TelemetryIngestionServiceTest` - gRPC service tests
- `RedisLuaRateLimiterTest` - Rate limiting behavior
- `RotatingBloomFilterDeduplicatorTest` - Deduplication logic
- `ConsistentHashRouterTest` - Partition routing

## 🔧 Performance Tuning

### Virtual Threads

Enable Virtual Threads for high concurrency:

```yaml
spring:
  threads:
    virtual:
      enabled: true
```

### gRPC Configuration

```yaml
nexus:
  ingestion:
    grpc:
      max-concurrent-calls-per-connection: 1000
      max-connection-age: 5m
      keepalive-time: 30s
```

### Kafka Producer Tuning

```yaml
spring:
  kafka:
    producer:
      batch-size: 65536
      linger-ms: 10
      compression-type: snappy
      acks: 1  # Leader acknowledgment only
      buffer-memory: 33554432  # 32MB
```

## ✅ Current Status

**Implementation Status**: ✅ **COMPLETED (Phase 1)**

### Implemented Features
- [x] gRPC server with OTel OTLP protocol
- [x] Redis-based token bucket rate limiter
- [x] Rotating dual Bloom filter deduplication
- [x] Consistent hash routing to Kafka
- [x] Schema Registry integration
- [x] DLQ publishing for failures
- [x] Reactive backpressure handling
- [x] Prometheus metrics

### Known Limitations
- Single Redis instance (not clustered)
- No circuit breaker for Kafka producer
- Bloom filter rotation not tested under load

## 🚧 Future Enhancements

- [ ] Redis cluster support for HA
- [ ] Circuit breaker for Kafka failures
- [ ] Adaptive rate limiting based on system load
- [ ] Per-service rate limiting (not just per-tenant)
- [ ] gRPC health checks & readiness probes
- [ ] Distributed tracing with OpenTelemetry
- [ ] Kafka producer retry with exponential backoff

## 🐛 Troubleshooting

### High Memory Usage
- Check Bloom filter size: `bloom_filter_size_bytes` metric
- Reduce `expected-insertions` or increase `false-positive-rate`

### Rate Limiting Issues
- Verify Redis connectivity
- Check `ingestion_rate_limited_total` metric
- Adjust `default-tenant-rps` based on load

### Kafka Connection Failures
- Check `bootstrap-servers` configuration
- Verify Schema Registry connectivity
- Review `ingestion_dlq_published_total` for serialization errors

## 📚 Related Documentation

- [Implementation Plan](../../../doc/implementation_plan.md) - Overall architecture
- [Phase 1 Tasks](../../../doc/phase1_task_tracker.md) - Development checklist
- [Protobuf Schemas](../../shared/shared-proto) - Message definitions

## 🤝 Dependencies

### Upstream
- **OTel Collectors** (Grafana Alloy) - Send normalized telemetry

### Downstream
- **Apache Kafka** - Event backbone
- **Confluent Schema Registry** - Protobuf schema management
- **Redis** - Rate limiting & Bloom filter storage

---

**Service Port**: 9090 (gRPC)  
**Health Check**: `/actuator/health`  
**Metrics**: `/actuator/prometheus`
