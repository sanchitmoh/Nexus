# Query API Service

## 📋 Overview

The **Query API** provides a unified GraphQL and REST interface for querying telemetry data from ClickHouse and metadata from PostgreSQL. It implements the **read side** of the CQRS pattern, with optimized queries, caching, and rate limiting for multi-tenant environments.

## 🎯 Responsibilities

- **GraphQL API**: Flexible queries with field selection and nested resolvers
- **REST API**: Simple HTTP endpoints for common queries
- **Multi-Tenant Queries**: Row-level security with tenant isolation
- **Query Optimization**: Materialized views, indexed columns, and query hints
- **Caching**: Redis-backed query result caching with TTL
- **Rate Limiting**: Per-tenant query quotas
- **Pact Contracts**: Consumer-driven contract testing (planned)

## 🏗️ Architecture

```
┌──────────────────────────────────────┐
│ API Consumers                        │
│ - Web Dashboard                      │
│ - Mobile Apps                        │
│ - CLI Tools                          │
└──────────────┬───────────────────────┘
               │ HTTP/GraphQL
               ↓
┌──────────────────────────────────────────────────────┐
│  Query API Service                                   │
│  ┌────────────────────────────────────────────────┐  │
│  │ Kong API Gateway (planned)                     │  │
│  │ - API Key Validation                           │  │
│  │ - Rate Limiting                                │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ GraphQL Controller                             │  │
│  │ - Query Resolvers                              │  │
│  │ - Field Selection                              │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ REST Controller                                │  │
│  │ - /api/v1/traces                               │  │
│  │ - /api/v1/metrics                              │  │
│  │ - /api/v1/logs                                 │  │
│  │ - /api/v1/incidents                            │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Query Service Layer                            │  │
│  │ - Tenant Isolation                             │  │
│  │ - Query Optimization                           │  │
│  │ - Result Transformation                        │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Cache Layer (Redis)                            │  │
│  │ - Query result caching                         │  │
│  │ - TTL-based expiration                         │  │
│  └────────────────────────────────────────────────┘  │
└──────────────┬───────────────────────────────────────┘
               ↓
┌──────────────────────────────────────┐
│ Data Sources                         │
│ - ClickHouse (traces, metrics, logs) │
│ - PostgreSQL (incidents, alerts)     │
└──────────────────────────────────────┘
```

## 🔧 Technology Stack

- **Java 21** with Virtual Threads
- **Spring Boot 3.4.6** with WebFlux
- **Spring GraphQL** for GraphQL API
- **ClickHouse JDBC 0.7.2** for time-series queries
- **PostgreSQL JDBC** for metadata queries
- **Redis** for query caching (planned)
- **Pact** for contract testing (planned)

## 📁 Project Structure

```
query-api/
├── src/main/java/com/nexus/query/
│   ├── QueryApiApplication.java              # Spring Boot entry point
│   ├── controller/
│   │   ├── QueryController.java              # REST endpoints
│   │   └── GraphQLController.java            # GraphQL resolvers (planned)
│   ├── service/
│   │   ├── TraceQueryService.java            # Trace queries
│   │   ├── MetricQueryService.java           # Metric queries
│   │   ├── LogQueryService.java              # Log queries
│   │   └── IncidentQueryService.java         # Incident queries
│   ├── repository/
│   │   ├── ClickHouseTraceRepository.java
│   │   ├── ClickHouseMetricRepository.java
│   │   └── PostgresIncidentRepository.java
│   ├── model/
│   │   ├── TraceQueryRequest.java
│   │   ├── MetricQueryRequest.java
│   │   └── QueryResult.java
│   └── security/
│       ├── TenantContext.java                # Tenant isolation
│       └── QueryRateLimiter.java             # Rate limiting
├── src/main/resources/
│   ├── application.yml
│   └── graphql/
│       └── schema.graphqls                   # GraphQL schema
└── pom.xml
```

## ⚙️ Configuration

### application.yml

```yaml
spring:
  threads:
    virtual:
      enabled: true
  
  datasource:
    clickhouse:
      url: jdbc:clickhouse://localhost:8123/nexus
      username: default
      password: ""
      hikari:
        maximum-pool-size: 20
        minimum-idle: 5
        connection-timeout: 30000
    
    postgres:
      url: jdbc:postgresql://localhost:5432/nexus
      username: nexus
      password: nexus
      hikari:
        maximum-pool-size: 10

nexus:
  query:
    max-result-size: 10000
    default-limit: 100
    cache-ttl-seconds: 300
    rate-limit:
      enabled: true
      requests-per-minute: 100
```

## 🔑 Key Components

### 1. REST Controller

Simple HTTP endpoints:

```java
@RestController
@RequestMapping("/api/v1")
public class QueryController {
    
    private final JdbcTemplate clickHouseJdbc;
    private final JdbcTemplate postgresJdbc;
    
    @GetMapping("/traces")
    public Mono<List<Map<String, Object>>> queryTraces(
            @RequestParam String tenantId,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) String serviceName,
            @RequestParam(required = false) Long startTimeMs,
            @RequestParam(required = false) Long endTimeMs,
            @RequestParam(defaultValue = "100") int limit) {
        
        return Mono.fromCallable(() -> {
            StringBuilder sql = new StringBuilder(
                "SELECT * FROM nexus.traces WHERE tenant_id = ?"
            );
            List<Object> params = new ArrayList<>();
            params.add(tenantId);
            
            if (traceId != null) {
                sql.append(" AND trace_id = ?");
                params.add(traceId);
            }
            if (serviceName != null) {
                sql.append(" AND service_name = ?");
                params.add(serviceName);
            }
            if (startTimeMs != null) {
                sql.append(" AND start_time_nanos >= ?");
                params.add(startTimeMs * 1_000_000);
            }
            if (endTimeMs != null) {
                sql.append(" AND start_time_nanos <= ?");
                params.add(endTimeMs * 1_000_000);
            }
            
            sql.append(" ORDER BY start_time_nanos DESC LIMIT ?");
            params.add(clamp(limit));
            
            return clickHouseJdbc.queryForList(sql.toString(), params.toArray());
        }).subscribeOn(Schedulers.boundedElastic());
    }
    
    @GetMapping("/incidents")
    public Mono<List<Map<String, Object>>> queryIncidents(
            @RequestParam String tenantId,
            @RequestParam(defaultValue = "100") int limit) {
        
        return Mono.fromCallable(() -> {
            String sql = """
                SELECT 
                    i.incident_id,
                    i.tenant_id,
                    i.severity,
                    i.title,
                    i.status,
                    i.created_at,
                    i.resolved_at,
                    COUNT(a.alert_id) as alert_count
                FROM incidents i
                LEFT JOIN alerts a ON i.incident_id = a.incident_id
                WHERE i.tenant_id = ?
                GROUP BY i.incident_id
                ORDER BY i.created_at DESC
                LIMIT ?
                """;
            
            return postgresJdbc.queryForList(sql, tenantId, clamp(limit));
        }).subscribeOn(Schedulers.boundedElastic());
    }
    
    private static int clamp(int limit) {
        return Math.min(Math.max(1, limit), 10000);
    }
}
```

### 2. GraphQL Schema (Planned)

```graphql
type Query {
  traces(
    tenantId: String!
    traceId: String
    serviceName: String
    startTimeMs: Long
    endTimeMs: Long
    limit: Int = 100
  ): [Trace!]!
  
  trace(tenantId: String!, traceId: String!): Trace
  
  metrics(
    tenantId: String!
    metricName: String!
    serviceName: String
    startTimeMs: Long!
    endTimeMs: Long!
    aggregation: AggregationType = NONE
  ): [MetricDataPoint!]!
  
  incidents(
    tenantId: String!
    status: IncidentStatus
    severity: Severity
    limit: Int = 100
  ): [Incident!]!
}

type Trace {
  traceId: String!
  spans: [Span!]!
  duration: Long!
  serviceName: String!
  startTime: Long!
}

type Span {
  spanId: String!
  parentSpanId: String
  operationName: String!
  duration: Long!
  status: SpanStatus!
  attributes: JSON!
}

type Incident {
  incidentId: String!
  severity: Severity!
  title: String!
  status: IncidentStatus!
  alerts: [Alert!]!
  createdAt: String!
  resolvedAt: String
}

enum AggregationType {
  NONE
  AVG
  SUM
  MIN
  MAX
  P50
  P95
  P99
}
```

### 3. Query Optimization

ClickHouse query hints and optimizations:

```java
public List<Map<String, Object>> queryTraces(TraceQueryRequest request) {
    String sql = """
        SELECT 
            trace_id,
            span_id,
            service_name,
            operation_name,
            duration_nanos,
            status_code
        FROM nexus.traces
        WHERE tenant_id = ?
          AND start_time_nanos BETWEEN ? AND ?
          AND service_name IN (?)
        ORDER BY start_time_nanos DESC
        LIMIT ?
        SETTINGS 
            max_threads = 4,
            max_memory_usage = 1000000000
        """;
    
    // Use PREWHERE for efficient filtering on indexed columns
    if (request.serviceName() != null) {
        sql = sql.replace("WHERE", "PREWHERE service_name = ? WHERE");
    }
    
    return clickHouseJdbc.queryForList(sql, params);
}
```

### 4. Tenant Isolation

Row-level security:

```java
@Component
public class TenantContext {
    private static final ThreadLocal<String> currentTenant = new ThreadLocal<>();
    
    public static void setTenantId(String tenantId) {
        currentTenant.set(tenantId);
    }
    
    public static String getTenantId() {
        String tenantId = currentTenant.get();
        if (tenantId == null) {
            throw new SecurityException("No tenant context set");
        }
        return tenantId;
    }
    
    public static void clear() {
        currentTenant.remove();
    }
}

// Interceptor to set tenant from JWT
@Component
public class TenantInterceptor implements WebFilter {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String tenantId = exchange.getRequest()
            .getHeaders()
            .getFirst("X-Tenant-ID");
        
        if (tenantId != null) {
            TenantContext.setTenantId(tenantId);
        }
        
        return chain.filter(exchange)
            .doFinally(signal -> TenantContext.clear());
    }
}
```

## 🚀 Running the Service

### Standalone

```bash
cd nexus-platform/services/query-api
mvn spring-boot:run
```

### With Docker

```bash
docker build -t nexus/query-api:latest .
docker run -p 8088:8088 nexus/query-api:latest
```

## 📊 Metrics & Monitoring

Prometheus metrics:

- `query_requests_total` - Total queries by endpoint
- `query_duration_seconds` - Query latency histogram
- `query_result_size` - Result size histogram
- `query_cache_hit_ratio` - Cache effectiveness
- `query_rate_limited_total` - Rate-limited requests

## 🧪 Testing

### Unit Tests

```bash
mvn test
```

### Integration Tests

Integration test with Testcontainers:

```java
@SpringBootTest
@Testcontainers
class QueryIncidentsIT {
    
    @Container
    static PostgreSQLContainer<?> postgres = 
        new PostgreSQLContainer<>("postgres:16-alpine");
    
    @BeforeAll
    static void setup() {
        // Insert test data
        try (Connection conn = postgres.createConnection("")) {
            Statement stmt = conn.createStatement();
            stmt.execute("""
                INSERT INTO incidents (tenant_id, incident_id, severity, title, status)
                VALUES ('tenant1', 'inc1', 'CRITICAL', 'Test Incident', 'OPEN')
                """);
        }
    }
    
    @Test
    void shouldQueryIncidents() {
        // Query via REST API
        List<Map<String, Object>> incidents = 
            restTemplate.getForObject(
                "/api/v1/incidents?tenantId=tenant1",
                List.class
            );
        
        assertThat(incidents).hasSize(1);
        assertThat(incidents.get(0).get("title")).isEqualTo("Test Incident");
    }
}
```

## ✅ Current Status

**Implementation Status**: ✅ **COMPLETED (Phase 1 - Basic)**

### Implemented Features
- [x] REST API for traces and incidents
- [x] ClickHouse query integration
- [x] PostgreSQL query integration
- [x] Tenant ID filtering
- [x] Limit clamping (1-10000)
- [x] Integration tests

### Planned Features
- [ ] GraphQL API with schema
- [ ] Redis query caching
- [ ] Rate limiting per tenant
- [ ] Pact contract testing
- [ ] Query result pagination
- [ ] Advanced filtering (regex, wildcards)
- [ ] Aggregation functions

## 🚧 Future Enhancements

- [ ] GraphQL subscriptions for real-time updates
- [ ] Query builder UI
- [ ] Saved queries / dashboards
- [ ] Export to CSV/JSON
- [ ] Query performance analytics
- [ ] Materialized view management
- [ ] Query cost estimation

## 🐛 Troubleshooting

### Slow Queries
- Check ClickHouse query execution plan
- Verify indexes on filtered columns
- Use PREWHERE for early filtering
- Reduce time range or limit

### High Memory Usage
- Reduce max result size
- Enable query result streaming
- Optimize ClickHouse `max_memory_usage` setting

### Connection Pool Exhausted
- Increase `maximum-pool-size`
- Review slow queries blocking connections
- Add connection timeout alerts

## 📚 Related Documentation

- [ClickHouse Query Optimization](https://clickhouse.com/docs/en/guides/improving-query-performance/sparse-primary-indexes)
- [GraphQL Best Practices](https://graphql.org/learn/best-practices/)
- [Pact Contract Testing](https://docs.pact.io/)

## 🤝 Dependencies

### Upstream
- **ClickHouse** - Telemetry data
- **PostgreSQL** - Metadata (incidents, alerts)
- **Redis** - Query caching (planned)

### Downstream
- **Web Dashboard** - Primary consumer
- **Mobile Apps** - Secondary consumers

---

**Service Port**: 8088 (HTTP)  
**Health Check**: `/actuator/health`  
**Metrics**: `/actuator/prometheus`  
**API Base**: `/api/v1`
