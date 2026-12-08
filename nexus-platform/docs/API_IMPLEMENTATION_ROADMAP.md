# NexusObserver API Implementation Roadmap

**Date:** 2026-07-21  
**Version:** 1.0  
**Timeline:** 6 weeks (3 sprints)  
**Goal:** Transform API from 15% → 100% completeness

---

## Executive Summary

This roadmap outlines the **complete implementation** of the NexusObserver Query API, adding:
- ✅ REST API v2 with modern patterns
- ✅ GraphQL endpoint with full schema
- ✅ Cursor-based pagination
- ✅ HATEOAS hypermedia controls
- ✅ RFC 7807 error handling
- ✅ Rate limiting & security
- ✅ OpenAPI documentation
- ✅ All missing endpoints from v1

**Total Effort:** ~18-22 developer-days across 6 weeks

---

## Sprint Breakdown

### Sprint 1: Foundation & v2 Core (Week 1-2)
**Goal:** Get v2 endpoints working with modern response format  
**Effort:** 8 days  
**Priority:** 🔴 CRITICAL

### Sprint 2: GraphQL & Advanced Features (Week 3-4)
**Goal:** Add GraphQL layer and pagination improvements  
**Effort:** 7 days  
**Priority:** 🟡 HIGH

### Sprint 3: Polish & Production Readiness (Week 5-6)
**Goal:** Security, docs, monitoring, final testing  
**Effort:** 5 days  
**Priority:** 🟢 MEDIUM

---

## Sprint 1: Foundation & v2 Core (Days 1-8)

### Day 1: Project Setup & DTOs

**Tasks:**
1. Create response DTO classes (replace raw JDBC maps)
2. Add Jackson configuration for camelCase
3. Create pagination response wrappers
4. Add Spring Boot validation dependencies

**Deliverables:**
```java
// New DTOs
public record TraceResponseV2(
    String traceId,
    String spanId,
    ServiceInfo service,
    String operation,
    Instant timestamp,
    Duration duration,
    StatusInfo status,
    Map<String, Object> _links
) {}

public record ServiceInfo(String name, String environment) {}
public record StatusInfo(String code, boolean isError) {}

public record PaginatedResponse<T>(
    List<T> data,
    PaginationInfo pagination,
    Map<String, Object> _links
) {}

public record PaginationInfo(
    String cursor,
    int size,
    boolean hasMore
) {}
```

**Acceptance Criteria:**
- [ ] All DTOs compile
- [ ] Jackson serializes to camelCase
- [ ] Unit tests pass

**Effort:** 1 day

---

### Day 2-3: v2 Traces Endpoint

**Tasks:**
1. Create `TracesV2Controller`
2. Implement cursor-based pagination
3. Add HATEOAS link generation
4. Convert timestamp to ISO-8601
5. Add request validation

**Implementation:**
```java
@RestController
@RequestMapping("/api/v2")
@Tag(name = "Traces v2", description = "Distributed trace queries")
public class TracesV2Controller {

    @GetMapping("/traces")
    public ResponseEntity<PaginatedResponse<TraceResponseV2>> getTraces(
        @RequestHeader("X-Tenant-Id") String tenantId,
        @RequestParam(required = false) String service,
        @RequestParam(required = false) String cursor,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        var traces = traceService.queryWithCursor(tenantId, service, cursor, size);
        var response = PaginatedResponse.of(traces);
        return ResponseEntity.ok(response);
    }
}
```

**Cursor Implementation:**
```java
public class CursorCodec {
    // Encode: { "id": "span-123", "timestamp": 1721472000000 }
    public static String encode(String lastId, long lastTimestamp) {
        var json = String.format("{\"id\":\"%s\",\"ts\":%d}", lastId, lastTimestamp);
        return Base64.getUrlEncoder().encodeToString(json.getBytes());
    }
    
    // Decode: Extract id and timestamp for WHERE clause
    public static CursorData decode(String cursor) {
        var json = new String(Base64.getUrlDecoder().decode(cursor));
        // Parse JSON and return CursorData(id, timestamp)
    }
}

// SQL with cursor
SELECT * FROM traces 
WHERE tenant_id = ?
  AND (start_time, span_id) < (?, ?)  -- Cursor comparison
ORDER BY start_time DESC, span_id DESC
LIMIT ?
```

**Acceptance Criteria:**
- [ ] GET /api/v2/traces returns proper v2 format
- [ ] Cursor pagination works forward
- [ ] HATEOAS links present in response
- [ ] Service filter works
- [ ] Integration test passes

**Effort:** 2 days

---

### Day 4: v2 Incidents Endpoint

**Tasks:**
1. Create `IncidentsV2Controller`
2. Apply same patterns as traces
3. Add severity/state filters
4. Add cursor pagination

**Implementation:**
```java
@GetMapping("/api/v2/incidents")
public ResponseEntity<PaginatedResponse<IncidentResponseV2>> getIncidents(
    @RequestHeader("X-Tenant-Id") String tenantId,
    @RequestParam(required = false) Severity severity,
    @RequestParam(required = false) IncidentState state,
    @RequestParam(required = false) String cursor,
    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
) {
    var incidents = incidentService.queryWithCursor(tenantId, severity, state, cursor, size);
    return ResponseEntity.ok(PaginatedResponse.of(incidents));
}

public record IncidentResponseV2(
    String incidentId,
    Severity severity,
    IncidentState state,
    String title,
    String summary,
    Instant openedAt,
    Instant resolvedAt,
    List<String> affectedServices,
    Map<String, Object> _links
) {}
```

**Acceptance Criteria:**
- [ ] GET /api/v2/incidents returns v2 format
- [ ] Severity filter works
- [ ] State filter works
- [ ] Cursor pagination works
- [ ] Integration test passes

**Effort:** 1 day

---

### Day 5: RFC 7807 Error Handling

**Tasks:**
1. Create `@ControllerAdvice` for global error handling
2. Implement RFC 7807 response structure
3. Define error type URIs
4. Add custom exception classes

**Implementation:**
```java
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(TraceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleTraceNotFound(TraceNotFoundException ex) {
        var problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.NOT_FOUND,
            ex.getMessage()
        );
        problem.setType(URI.create("https://api.nexusobserver.com/errors/trace-not-found"));
        problem.setTitle("Trace Not Found");
        problem.setProperty("traceId", ex.getTraceId());
        problem.setProperty("tenantId", ex.getTenantId());
        
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ProblemDetail> handleValidation(ValidationException ex) {
        var problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST,
            ex.getMessage()
        );
        problem.setType(URI.create("https://api.nexusobserver.com/errors/validation-failed"));
        problem.setTitle("Validation Failed");
        problem.setProperty("violations", ex.getViolations());
        
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ProblemDetail> handleRateLimit(RateLimitExceededException ex) {
        var problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.TOO_MANY_REQUESTS,
            "Rate limit exceeded"
        );
        problem.setType(URI.create("https://api.nexusobserver.com/errors/rate-limit-exceeded"));
        problem.setTitle("Rate Limit Exceeded");
        problem.setProperty("limit", ex.getLimit());
        problem.setProperty("retryAfter", ex.getRetryAfterSeconds());
        
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header("Retry-After", String.valueOf(ex.getRetryAfterSeconds()))
            .body(problem);
    }
}

// Error documentation page
@RestController
@RequestMapping("/errors")
public class ErrorDocumentationController {
    
    @GetMapping(value = "/{errorType}", produces = "text/html")
    public String getErrorDocumentation(@PathVariable String errorType) {
        // Return HTML documentation for this error type
        // e.g., /errors/trace-not-found shows causes & solutions
    }
}
```

**Acceptance Criteria:**
- [ ] All exceptions return RFC 7807 format
- [ ] Error type URIs documented
- [ ] Custom fields present per error type
- [ ] HTML error docs accessible
- [ ] Tests cover all error scenarios

**Effort:** 1 day

---

### Day 6: Deprecation Headers & v1 Updates

**Tasks:**
1. Create interceptor for deprecation headers
2. Add headers to all v1 endpoints
3. Document migration guide
4. Add sunset date enforcement logic

**Implementation:**
```java
@Component
public class DeprecationInterceptor implements HandlerInterceptor {
    
    private static final String SUNSET_DATE = "Sat, 01 Jul 2027 00:00:00 GMT";
    
    @Override
    public void postHandle(
        HttpServletRequest request,
        HttpServletResponse response,
        Object handler,
        ModelAndView modelAndView
    ) {
        if (request.getRequestURI().startsWith("/api/v1")) {
            response.addHeader("Deprecation", "true");
            response.addHeader("Sunset", SUNSET_DATE);
            response.addHeader("Link", 
                "<" + request.getRequestURI().replace("/v1/", "/v2/") + 
                ">; rel=\"successor-version\"");
            response.addHeader("Warning", 
                "299 - \"API v1 is deprecated. Migrate to v2 by 2027-07-01. " +
                "See https://docs.nexusobserver.com/api/migration\"");
        }
    }
}

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new DeprecationInterceptor());
    }
}
```

**Acceptance Criteria:**
- [ ] All v1 responses include deprecation headers
- [ ] Headers follow RFC 8594 format
- [ ] Link header points to v2 equivalent
- [ ] Migration guide published

**Effort:** 0.5 days

---

### Day 7: Missing v1 Endpoints (Metrics & Alerts)

**Tasks:**
1. Implement GET /api/v1/metrics
2. Implement GET /api/v1/alerts
3. Add basic filtering
4. Add deprecation headers

**Implementation:**
```java
// Metrics endpoint
@GetMapping("/api/v1/metrics")
public List<Map<String, Object>> getMetrics(
    @RequestHeader("X-Tenant-Id") String tenantId,
    @RequestParam String metricName,
    @RequestParam(required = false) String service,
    @RequestParam(defaultValue = "100") int limit
) {
    return clickHouse.queryForList(
        "SELECT tenant_id, metric_name, service_name, timestamp, value " +
        "FROM nexus.metrics " +
        "WHERE tenant_id = ? AND metric_name = ?" +
        (service == null ? "" : " AND service_name = ?") +
        " ORDER BY timestamp DESC LIMIT ?",
        service == null ? new Object[]{tenantId, metricName, limit}
                        : new Object[]{tenantId, metricName, service, limit}
    );
}

// Alerts endpoint
@GetMapping("/api/v1/alerts")
public List<Map<String, Object>> getAlerts(
    @RequestHeader("X-Tenant-Id") String tenantId,
    @RequestParam(required = false) String status,
    @RequestParam(defaultValue = "100") int limit
) {
    return postgres.queryForList(
        "SELECT alert_id, severity, status, title, fired_at " +
        "FROM alerts " +
        "WHERE detail->>'tenantId' = ?" +
        (status == null ? "" : " AND status = ?") +
        " ORDER BY fired_at DESC LIMIT ?",
        status == null ? new Object[]{tenantId, limit}
                       : new Object[]{tenantId, status, limit}
    );
}
```

**Acceptance Criteria:**
- [ ] GET /api/v1/metrics works
- [ ] GET /api/v1/alerts works
- [ ] Deprecation headers present
- [ ] Integration tests pass

**Effort:** 1 day

---

### Day 8: v2 Metrics & Alerts Endpoints

**Tasks:**
1. Create v2 versions with proper DTOs
2. Add cursor pagination
3. Add HATEOAS links
4. Add advanced filtering

**Implementation:**
```java
@GetMapping("/api/v2/metrics")
public ResponseEntity<PaginatedResponse<MetricResponseV2>> getMetrics(
    @RequestHeader("X-Tenant-Id") String tenantId,
    @RequestParam String metricName,
    @RequestParam(required = false) String service,
    @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE_TIME) Instant startTime,
    @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE_TIME) Instant endTime,
    @RequestParam(required = false) String cursor,
    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
) {
    var metrics = metricService.queryWithCursor(
        tenantId, metricName, service, startTime, endTime, cursor, size
    );
    return ResponseEntity.ok(PaginatedResponse.of(metrics));
}

@GetMapping("/api/v2/alerts")
public ResponseEntity<PaginatedResponse<AlertResponseV2>> getAlerts(
    @RequestHeader("X-Tenant-Id") String tenantId,
    @RequestParam(required = false) AlertStatus status,
    @RequestParam(required = false) Priority priority,
    @RequestParam(required = false) String cursor,
    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
) {
    var alerts = alertService.queryWithCursor(tenantId, status, priority, cursor, size);
    return ResponseEntity.ok(PaginatedResponse.of(alerts));
}
```

**Acceptance Criteria:**
- [ ] v2 endpoints return proper format
- [ ] Time range filtering works
- [ ] Cursor pagination works
- [ ] Integration tests pass

**Effort:** 1.5 days

---

## Sprint 2: GraphQL & Advanced Features (Days 9-15)

### Day 9-10: GraphQL Setup & Schema

**Tasks:**
1. Add Spring Boot GraphQL dependencies
2. Create GraphQL schema files
3. Configure GraphiQL UI
4. Create basic resolvers

**Dependencies:**
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-graphql</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux</artifactId>
</dependency>
```

**Schema:**
```graphql
# schema.graphqls
type Query {
  traces(
    tenantId: ID!
    service: String
    startTime: DateTime
    endTime: DateTime
    first: Int = 20
    after: String
  ): TraceConnection!
  
  incidents(
    tenantId: ID!
    severity: Severity
    state: IncidentState
    first: Int = 20
    after: String
  ): IncidentConnection!
  
  metrics(
    tenantId: ID!
    metricName: String!
    service: String
    startTime: DateTime!
    endTime: DateTime!
    interval: Duration!
    aggregation: Aggregation!
  ): [MetricDataPoint!]!
  
  alerts(
    tenantId: ID!
    status: AlertStatus
    priority: Priority
    first: Int = 20
    after: String
  ): AlertConnection!
}

type Trace {
  traceId: ID!
  spanId: ID!
  service: ServiceInfo!
  operation: String!
  timestamp: DateTime!
  duration: Duration!
  status: StatusInfo!
  tags: [Tag!]!
  
  # Relationships
  relatedIncidents: [Incident!]!
  relatedAlerts: [Alert!]!
}

type Incident {
  incidentId: ID!
  severity: Severity!
  state: IncidentState!
  title: String!
  summary: String!
  openedAt: DateTime!
  resolvedAt: DateTime
  affectedServices: [String!]!
  
  # Relationships
  rootCauseTraces: [Trace!]!
  triggeredAlerts: [Alert!]!
}

type TraceConnection {
  edges: [TraceEdge!]!
  pageInfo: PageInfo!
}

type TraceEdge {
  cursor: String!
  node: Trace!
}

type PageInfo {
  hasNextPage: Boolean!
  hasPreviousPage: Boolean!
  startCursor: String
  endCursor: String
}

enum Severity {
  CRITICAL
  HIGH
  MEDIUM
  LOW
  INFO
}

enum IncidentState {
  OPEN
  INVESTIGATING
  RESOLVED
  CLOSED
}

enum AlertStatus {
  FIRING
  RESOLVED
  SILENCED
}

enum Priority {
  P0
  P1
  P2
  P3
  P4
}

enum Aggregation {
  AVG
  SUM
  MIN
  MAX
  COUNT
  P50
  P95
  P99
}

scalar DateTime
scalar Duration
```

**Resolvers:**
```java
@Controller
public class QueryResolver {
    
    @QueryMapping
    public TraceConnection traces(
        @Argument String tenantId,
        @Argument String service,
        @Argument Instant startTime,
        @Argument Instant endTime,
        @Argument Integer first,
        @Argument String after
    ) {
        return traceService.queryConnection(tenantId, service, startTime, endTime, first, after);
    }
    
    @SchemaMapping(typeName = "Trace", field = "relatedIncidents")
    public List<Incident> getRelatedIncidents(Trace trace) {
        return incidentService.findByTraceId(trace.getTraceId());
    }
}
```

**Acceptance Criteria:**
- [ ] GraphiQL UI accessible at /graphiql
- [ ] Schema compiles
- [ ] Basic queries work
- [ ] Pagination works

**Effort:** 2 days

---

### Day 11-12: GraphQL DataLoader & Optimization

**Tasks:**
1. Implement DataLoader for N+1 prevention
2. Add batch loading for relationships
3. Add field-level security
4. Optimize query performance

**DataLoader Implementation:**
```java
@Configuration
public class DataLoaderConfiguration {
    
    @Bean
    public DataLoader<String, Incident> incidentLoader(IncidentService service) {
        return DataLoader.newDataLoader((Set<String> traceIds) -> {
            // Batch load all incidents for these traces in one query
            Map<String, List<Incident>> incidents = service.findByTraceIds(traceIds);
            return CompletableFuture.completedFuture(
                traceIds.stream()
                    .map(id -> incidents.getOrDefault(id, List.of()))
                    .collect(Collectors.toList())
            );
        });
    }
    
    @Bean
    public DataLoader<String, List<Alert>> alertLoader(AlertService service) {
        return DataLoader.newDataLoader((Set<String> incidentIds) -> {
            Map<String, List<Alert>> alerts = service.findByIncidentIds(incidentIds);
            return CompletableFuture.completedFuture(
                incidentIds.stream()
                    .map(id -> alerts.getOrDefault(id, List.of()))
                    .collect(Collectors.toList())
            );
        });
    }
}

@Controller
public class TraceResolver {
    
    @SchemaMapping(typeName = "Trace", field = "relatedIncidents")
    public CompletableFuture<List<Incident>> getRelatedIncidents(
        Trace trace,
        DataLoader<String, List<Incident>> incidentLoader
    ) {
        return incidentLoader.load(trace.getTraceId());
    }
}
```

**Field-Level Security:**
```java
@PreAuthorize("hasAuthority('READ_INCIDENTS')")
@SchemaMapping(typeName = "Trace", field = "relatedIncidents")
public CompletableFuture<List<Incident>> getRelatedIncidents(...) {
    // Only accessible if user has READ_INCIDENTS permission
}
```

**Acceptance Criteria:**
- [ ] DataLoader batching works
- [ ] No N+1 queries (verify with logging)
- [ ] Field-level security enforced
- [ ] Performance tests pass

**Effort:** 2 days

---

### Day 13: Rate Limiting

**Tasks:**
1. Implement Redis-backed rate limiter
2. Add per-tenant quotas
3. Add rate limit headers
4. Add 429 error handling

**Implementation:**
```java
@Component
public class RateLimitInterceptor implements HandlerInterceptor {
    
    private final StringRedisTemplate redis;
    private final TenantPlanService tenantPlanService;
    
    @Override
    public boolean preHandle(
        HttpServletRequest request,
        HttpServletResponse response,
        Object handler
    ) throws Exception {
        String tenantId = request.getHeader("X-Tenant-Id");
        if (tenantId == null) {
            return true; // Let authentication handle it
        }
        
        var plan = tenantPlanService.getPlan(tenantId);
        int limitPerMinute = plan.getRateLimitPerMinute();
        
        String key = "rate_limit:" + tenantId + ":" + 
                     Instant.now().truncatedTo(ChronoUnit.MINUTES).getEpochSecond();
        
        Long count = redis.opsForValue().increment(key);
        redis.expire(key, Duration.ofMinutes(1));
        
        response.addHeader("X-RateLimit-Limit", String.valueOf(limitPerMinute));
        response.addHeader("X-RateLimit-Remaining", 
                          String.valueOf(Math.max(0, limitPerMinute - count)));
        response.addHeader("X-RateLimit-Reset", 
                          String.valueOf(Instant.now().truncatedTo(ChronoUnit.MINUTES)
                                        .plus(1, ChronoUnit.MINUTES).getEpochSecond()));
        
        if (count > limitPerMinute) {
            response.setStatus(429);
            response.addHeader("Retry-After", "60");
            throw new RateLimitExceededException(limitPerMinute, 60);
        }
        
        return true;
    }
}

public enum TenantPlan {
    FREE(100),      // 100 req/min
    PRO(1000),      // 1000 req/min
    ENTERPRISE(10000); // 10000 req/min
    
    private final int rateLimitPerMinute;
}
```

**Acceptance Criteria:**
- [ ] Rate limiting enforced per tenant
- [ ] Quotas differ by plan (FREE/PRO/ENTERPRISE)
- [ ] Headers present in all responses
- [ ] 429 errors with Retry-After
- [ ] Load tests verify limits

**Effort:** 1 day

---

### Day 14: OpenAPI Documentation

**Tasks:**
1. Add Springdoc OpenAPI dependency
2. Configure Swagger UI
3. Add API descriptions and examples
4. Generate OpenAPI 3.0 spec

**Dependencies:**
```xml
<dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
    <version>2.3.0</version>
</dependency>
```

**Configuration:**
```java
@Configuration
public class OpenApiConfig {
    
    @Bean
    public OpenAPI nexusObserverApi() {
        return new OpenAPI()
            .info(new Info()
                .title("NexusObserver API")
                .version("v2")
                .description("AI-Powered Observability & Anomaly Intelligence Platform API")
                .contact(new Contact()
                    .name("Platform Team")
                    .email("platform@nexusobserver.com")
                    .url("https://docs.nexusobserver.com"))
                .license(new License()
                    .name("MIT")
                    .url("https://opensource.org/licenses/MIT")))
            .servers(List.of(
                new Server().url("https://api.nexusobserver.com").description("Production"),
                new Server().url("https://api-staging.nexusobserver.com").description("Staging"),
                new Server().url("http://localhost:8080").description("Local")
            ))
            .components(new Components()
                .addSecuritySchemes("bearerAuth", new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT"))
            )
            .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}

// Enhanced controller with OpenAPI annotations
@Tag(name = "Traces v2", description = "Query distributed traces with cursor pagination")
@RestController
@RequestMapping("/api/v2")
public class TracesV2Controller {
    
    @Operation(
        summary = "Get traces",
        description = "Query traces with optional filters and cursor-based pagination",
        responses = {
            @ApiResponse(
                responseCode = "200",
                description = "Successful query",
                content = @Content(schema = @Schema(implementation = TraceResponsePage.class))
            ),
            @ApiResponse(
                responseCode = "400",
                description = "Invalid request parameters",
                content = @Content(schema = @Schema(implementation = ProblemDetail.class))
            ),
            @ApiResponse(
                responseCode = "429",
                description = "Rate limit exceeded",
                content = @Content(schema = @Schema(implementation = ProblemDetail.class))
            )
        }
    )
    @GetMapping("/traces")
    public ResponseEntity<PaginatedResponse<TraceResponseV2>> getTraces(
        @Parameter(description = "Tenant ID", required = true)
        @RequestHeader("X-Tenant-Id") String tenantId,
        
        @Parameter(description = "Filter by service name")
        @RequestParam(required = false) String service,
        
        @Parameter(description = "Pagination cursor from previous response")
        @RequestParam(required = false) String cursor,
        
        @Parameter(description = "Page size (1-100)", example = "20")
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        // ...
    }
}
```

**Acceptance Criteria:**
- [ ] Swagger UI accessible at /swagger-ui.html
- [ ] OpenAPI spec at /v3/api-docs
- [ ] All endpoints documented
- [ ] Examples provided
- [ ] Try-it-out works

**Effort:** 1 day

---

### Day 15: Integration Tests for Sprint 2

**Tasks:**
1. Write GraphQL integration tests
2. Write rate limiting tests
3. Write OpenAPI validation tests
4. Performance tests

**Tests:**
```java
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Testcontainers
class GraphQLIntegrationTest {
    
    @Test
    void testTracesQueryWithRelationships() {
        String query = """
            query {
              traces(tenantId: "tenant-123", first: 10) {
                edges {
                  node {
                    traceId
                    service { name }
                    relatedIncidents {
                      incidentId
                      severity
                    }
                  }
                }
                pageInfo {
                  hasNextPage
                  endCursor
                }
              }
            }
            """;
        
        var response = graphQLTestTemplate.postForResource(query);
        assertThat(response.isOk()).isTrue();
        assertThat(response.get("$.data.traces.edges", List.class)).isNotEmpty();
    }
}

@SpringBootTest
class RateLimitIntegrationTest {
    
    @Test
    void testRateLimitEnforced() {
        String tenantId = "free-tenant";
        int limit = 100; // FREE plan
        
        // Make 100 requests - should succeed
        for (int i = 0; i < limit; i++) {
            var response = restTemplate.exchange(
                "/api/v2/traces",
                HttpMethod.GET,
                new HttpEntity<>(headers("X-Tenant-Id", tenantId)),
                String.class
            );
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        
        // 101st request - should fail with 429
        var response = restTemplate.exchange(
            "/api/v2/traces",
            HttpMethod.GET,
            new HttpEntity<>(headers("X-Tenant-Id", tenantId)),
            String.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().get("Retry-After")).isNotNull();
    }
}
```

**Acceptance Criteria:**
- [ ] All integration tests pass
- [ ] Code coverage > 80%
- [ ] Performance benchmarks meet targets

**Effort:** 1 day

---

## Sprint 3: Polish & Production Readiness (Days 16-20)

### Day 16: HATEOAS Link Generation

**Tasks:**
1. Create link builder utility
2. Add links to all v2 responses
3. Add templated links for filtering
4. Document link relations

**Implementation:**
```java
@Component
public class HateoasLinkBuilder {
    
    public Map<String, Object> buildTraceLinks(String traceId, String tenantId) {
        return Map.of(
            "self", Map.of("href", "/api/v2/traces/" + traceId),
            "relatedIncidents", Map.of("href", "/api/v2/incidents?traceId=" + traceId),
            "relatedAlerts", Map.of("href", "/api/v2/alerts?traceId=" + traceId),
            "tenant", Map.of("href", "/api/v2/tenants/" + tenantId)
        );
    }
    
    public Map<String, Object> buildPaginationLinks(
        String basePath,
        Map<String, String> params,
        String cursor,
        boolean hasMore
    ) {
        var links = new HashMap<String, Object>();
        
        // Self link
        links.put("self", Map.of("href", buildUrl(basePath, params)));
        
        // Next link if more data available
        if (hasMore) {
            var nextParams = new HashMap<>(params);
            nextParams.put("cursor", cursor);
            links.put("next", Map.of("href", buildUrl(basePath, nextParams)));
        }
        
        return links;
    }
}
```

**Acceptance Criteria:**
- [ ] All v2 responses include _links
- [ ] Links are valid and clickable
- [ ] Pagination links work
- [ ] Tests verify link correctness

**Effort:** 1 day

---

### Day 17: Monitoring & Observability

**Tasks:**
1. Add Prometheus metrics for API
2. Add request/response logging
3. Create Grafana dashboard
4. Add alerting rules

**Metrics:**
```java
@Configuration
public class MetricsConfig {
    
    @Bean
    public MeterRegistryCustomizer<MeterRegistry> metricsCommonTags() {
        return registry -> registry.config()
            .commonTags("application", "query-api");
    }
    
    @Component
    public class ApiMetrics {
        private final Counter v1Requests;
        private final Counter v2Requests;
        private final Counter graphqlRequests;
        private final Timer requestDuration;
        private final Counter rateLimitExceeded;
        
        public ApiMetrics(MeterRegistry registry) {
            this.v1Requests = Counter.builder("api.requests")
                .tag("version", "v1")
                .description("Total v1 API requests (deprecated)")
                .register(registry);
            
            this.v2Requests = Counter.builder("api.requests")
                .tag("version", "v2")
                .description("Total v2 API requests")
                .register(registry);
            
            this.graphqlRequests = Counter.builder("api.requests")
                .tag("version", "graphql")
                .description("Total GraphQL requests")
                .register(registry);
            
            this.requestDuration = Timer.builder("api.request.duration")
                .description("API request duration")
                .register(registry);
            
            this.rateLimitExceeded = Counter.builder("api.rate_limit.exceeded")
                .description("Rate limit exceeded count")
                .register(registry);
        }
    }
}
```

**Grafana Dashboard:**
```json
{
  "dashboard": {
    "title": "NexusObserver API Metrics",
    "panels": [
      {
        "title": "Request Rate by Version",
        "targets": [
          {
            "expr": "rate(api_requests_total{version=\"v1\"}[5m])",
            "legendFormat": "v1 (deprecated)"
          },
          {
            "expr": "rate(api_requests_total{version=\"v2\"}[5m])",
            "legendFormat": "v2"
          },
          {
            "expr": "rate(api_requests_total{version=\"graphql\"}[5m])",
            "legendFormat": "GraphQL"
          }
        ]
      },
      {
        "title": "Rate Limit Exceeded",
        "targets": [
          {
            "expr": "sum by (tenant_id) (rate(api_rate_limit_exceeded_total[5m]))"
          }
        ]
      }
    ]
  }
}
```

**Acceptance Criteria:**
- [ ] Metrics exported to Prometheus
- [ ] Grafana dashboard imported
- [ ] Alerts configured
- [ ] Logging captures errors

**Effort:** 1 day

---

### Day 18: Security Hardening

**Tasks:**
1. Add API key authentication
2. Add JWT validation
3. Add CORS configuration
4. Add security headers

**Implementation:**
```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {
    
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable()) // Using JWT
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .requestMatchers("/api/**").authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.decoder(jwtDecoder()))
            )
            .addFilterBefore(apiKeyFilter(), UsernamePasswordAuthenticationFilter.class);
        
        return http.build();
    }
    
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        var configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("https://app.nexusobserver.com"));
        configuration.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of(
            "X-RateLimit-Limit",
            "X-RateLimit-Remaining",
            "X-RateLimit-Reset",
            "Deprecation",
            "Sunset",
            "Link"
        ));
        
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
    
    @Bean
    public OncePerRequestFilter apiKeyFilter() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain
            ) throws ServletException, IOException {
                String apiKey = request.getHeader("X-API-Key");
                if (apiKey != null && apiKeyService.isValid(apiKey)) {
                    var tenant = apiKeyService.getTenant(apiKey);
                    var auth = new ApiKeyAuthentication(tenant, apiKey);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
                filterChain.doFilter(request, response);
            }
        };
    }
}
```

**Acceptance Criteria:**
- [ ] JWT validation works
- [ ] API key authentication works
- [ ] CORS configured properly
- [ ] Security headers present
- [ ] Penetration tests pass

**Effort:** 1 day

---

### Day 19: Performance Testing & Optimization

**Tasks:**
1. Run k6 load tests
2. Identify bottlenecks
3. Add database indexes
4. Optimize queries
5. Add caching where appropriate

**k6 Tests:**
```javascript
// k6/api-load-test.js
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  stages: [
    { duration: '2m', target: 100 },  // Ramp up
    { duration: '5m', target: 100 },  // Sustain
    { duration: '2m', target: 0 },    // Ramp down
  ],
  thresholds: {
    'http_req_duration': ['p(95)<500', 'p(99)<1000'],
    'http_req_failed': ['rate<0.01'],
  },
};

export default function () {
  const params = {
    headers: {
      'X-Tenant-Id': 'load-test-tenant',
      'X-API-Key': __ENV.API_KEY,
    },
  };
  
  // Test v2 traces endpoint
  const r1 = http.get('https://api.nexusobserver.com/api/v2/traces?size=20', params);
  check(r1, {
    'v2 traces status 200': (r) => r.status === 200,
    'v2 traces has data': (r) => JSON.parse(r.body).data.length > 0,
    'v2 traces has pagination': (r) => JSON.parse(r.body).pagination !== undefined,
  });
  
  // Test GraphQL
  const graphqlQuery = JSON.stringify({
    query: `query {
      traces(tenantId: "load-test-tenant", first: 20) {
        edges { node { traceId service { name } } }
      }
    }`
  });
  const r2 = http.post('https://api.nexusobserver.com/graphql', graphqlQuery, {
    headers: { ...params.headers, 'Content-Type': 'application/json' },
  });
  check(r2, {
    'graphql status 200': (r) => r.status === 200,
    'graphql has data': (r) => JSON.parse(r.body).data !== undefined,
  });
  
  sleep(1);
}
```

**Optimizations:**
```sql
-- Add indexes for cursor pagination
CREATE INDEX idx_traces_cursor ON nexus.traces (tenant_id, start_time DESC, span_id DESC);
CREATE INDEX idx_incidents_cursor ON incidents (detail->>'tenantId', opened_at DESC, incident_id DESC);

-- Add index for service filter
CREATE INDEX idx_traces_service ON nexus.traces (tenant_id, service_name, start_time DESC);
```

**Caching:**
```java
@Configuration
@EnableCaching
public class CacheConfig {
    
    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        var config = RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(Duration.ofMinutes(5))
            .serializeValuesWith(RedisSerializationContext.SerializationPair
                .fromSerializer(new GenericJackson2JsonRedisSerializer()));
        
        return RedisCacheManager.builder(connectionFactory)
            .cacheDefaults(config)
            .build();
    }
}

@Service
public class TraceService {
    
    @Cacheable(value = "traces", key = "#tenantId + ':' + #cursor + ':' + #size")
    public PaginatedResponse<TraceResponseV2> queryWithCursor(
        String tenantId, String cursor, int size
    ) {
        // Query implementation
    }
}
```

**Acceptance Criteria:**
- [ ] P95 latency < 500ms
- [ ] P99 latency < 1000ms
- [ ] Error rate < 1%
- [ ] Sustain 1000 req/sec

**Effort:** 1 day

---

### Day 20: Final Testing & Documentation

**Tasks:**
1. End-to-end testing
2. Update README with API examples
3. Create migration guide
4. Final code review
5. Deploy to staging

**Migration Guide:**
```markdown
# Migrating from v1 to v2 API

## Step 1: Update Base URL
- Old: `https://api.nexusobserver.com/api/v1`
- New: `https://api.nexusobserver.com/api/v2`

## Step 2: Update Request Parameters
### Traces
**v1:**
```
GET /api/v1/traces?tenant_id=tenant-123&offset=20&limit=10
```

**v2:**
```
GET /api/v2/traces?tenantId=tenant-123&size=10&cursor=eyJpZCI6IjEyMyJ9
```

## Step 3: Update Response Parsing
**v1 Response:**
```json
[
  {
    "trace_id": "abc-123",
    "start_time": "2026-07-21 10:00:00"
  }
]
```

**v2 Response:**
```json
{
  "data": [
    {
      "traceId": "abc-123",
      "timestamp": "2026-07-21T10:00:00Z"
    }
  ],
  "pagination": {
    "nextCursor": "eyJpZCI6IjEyNCJ9",
    "hasMore": true
  }
}
```

## Step 4: Implement Cursor Pagination
```java
String cursor = null;
do {
    String url = cursor == null 
        ? "/api/v2/traces?size=100"
        : "/api/v2/traces?cursor=" + cursor + "&size=100";
    
    Response response = client.get(url);
    processTraces(response.getData());
    
    cursor = response.getPagination().getNextCursor();
} while (response.getPagination().isHasMore());
```

## Step 5: Test & Deploy
1. Test in staging environment
2. Run parallel v1/v2 for one week
3. Monitor error rates
4. Switch production traffic
5. Decommission v1 after sunset date
```

**Acceptance Criteria:**
- [ ] All tests pass (unit + integration)
- [ ] Documentation complete
- [ ] Migration guide published
- [ ] Staging deployment successful
- [ ] Code review approved

**Effort:** 1 day

---

## Rollout Plan

### Week 7: Staging Validation
- Deploy to staging environment
- Run smoke tests
- Performance validation
- Security audit
- Fix any critical issues

### Week 8: Production Rollout
- **Phase 1 (Day 1-2):** Blue/green deployment
- **Phase 2 (Day 3-5):** 10% traffic to new endpoints
- **Phase 3 (Day 6-7):** 50% traffic split
- **Phase 4 (Week 2):** 100% traffic, monitor

### Week 9-52: v1 Sunset Process
- T-90 days: Email migration notices
- T-60 days: Log warnings for v1 usage
- T-30 days: Soft rate limit v1 (lower quotas)
- T-14 days: Final migration notice
- T-0 days: v1 returns 410 Gone

---

## Success Metrics

### Sprint 1 (Foundation)
- [ ] 4 v2 endpoints implemented
- [ ] RFC 7807 errors working
- [ ] Deprecation headers on v1
- [ ] API completeness: 15% → 60%

### Sprint 2 (Advanced Features)
- [ ] GraphQL endpoint working
- [ ] Rate limiting enforced
- [ ] OpenAPI docs published
- [ ] API completeness: 60% → 85%

### Sprint 3 (Production Ready)
- [ ] All tests passing
- [ ] Performance targets met
- [ ] Security hardened
- [ ] API completeness: 85% → 100%

### Post-Launch
- [ ] 95% adoption of v2 within 3 months
- [ ] <1% error rate
- [ ] P99 latency <1s
- [ ] Zero security incidents

---

## Risk Mitigation

| Risk | Probability | Impact | Mitigation |
|------|-------------|--------|------------|
| GraphQL complexity underestimated | MEDIUM | HIGH | Start with simple queries, iterate |
| Performance doesn't meet targets | LOW | HIGH | Early load testing, have optimization sprint ready |
| Breaking changes affect clients | LOW | CRITICAL | Comprehensive integration tests, staging validation |
| Cursor pagination edge cases | MEDIUM | MEDIUM | Extensive unit tests, fuzz testing |
| Rate limiting too aggressive | MEDIUM | MEDIUM | Start with high limits, monitor, adjust |
| Security vulnerabilities | LOW | CRITICAL | Security audit before production, penetration testing |

---

## Dependencies

### External
- None - All features can be implemented with existing infrastructure

### Internal
- ClickHouse writer must handle increased query load
- Redis must be available for rate limiting and caching
- PostgreSQL must handle increased connections for incidents/alerts

### Team
- 1 senior backend engineer (full-time for 6 weeks)
- 1 frontend engineer (part-time for integration)
- 1 QA engineer (part-time for testing)

---

## Budget

### Development Time
- **Sprint 1:** 8 days × $500/day = **$4,000**
- **Sprint 2:** 7 days × $500/day = **$3,500**
- **Sprint 3:** 5 days × $500/day = **$2,500**
- **Total:** 20 days = **$10,000**

### Infrastructure
- Staging environment: $200/month
- Load testing: $100 (one-time)
- Security audit: $1,000 (one-time)
- **Total:** **$1,300**

### Grand Total: **$11,300**

---

## Appendix: Testing Checklist

### Unit Tests
- [ ] DTO serialization/deserialization
- [ ] Cursor encoding/decoding
- [ ] Link generation
- [ ] Error response formatting
- [ ] Rate limit calculation
- [ ] Input validation

### Integration Tests
- [ ] v2 endpoints return correct format
- [ ] Cursor pagination works forward
- [ ] GraphQL queries execute
- [ ] DataLoader batching works
- [ ] Rate limiting enforced
- [ ] RFC 7807 errors returned
- [ ] Deprecation headers present

### Performance Tests
- [ ] Sustain 1000 req/sec
- [ ] P95 latency < 500ms
- [ ] P99 latency < 1000ms
- [ ] Error rate < 1%
- [ ] No memory leaks
- [ ] Database connection pool stable

### Security Tests
- [ ] JWT validation works
- [ ] API key authentication works
- [ ] Rate limiting per tenant
- [ ] CORS properly configured
- [ ] No SQL injection vulnerabilities
- [ ] No XSS vulnerabilities

### End-to-End Tests
- [ ] Full v1 → v2 migration flow
- [ ] GraphQL client integration
- [ ] Mobile app pagination
- [ ] Error handling in clients
- [ ] Monitoring alerts fire correctly

---

**Document Owner:** Platform Team  
**Last Updated:** 2026-07-21  
**Next Review:** End of Sprint 1 (Day 8)
