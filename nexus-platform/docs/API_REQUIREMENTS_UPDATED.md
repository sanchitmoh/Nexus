# NexusObserver API Requirements - Updated Specification

**Date:** 2026-07-21  
**Version:** 2.0  
**Status:** Synchronized with Current Reality  
**Previous Version:** Planned Architecture (Aspirational)

---

## Document Purpose

This document **updates** the API requirements to reflect:
1. **What currently exists** (the baseline)
2. **What must be built** (the requirements)
3. **Implementation priorities** (the order)

Previous documentation described an **aspirational architecture**. This version provides a **realistic, actionable specification** aligned with the roadmap.

---

## Current Baseline (What Exists Today)

### Implemented Features ✅

| Feature | Status | Notes |
|---------|--------|-------|
| **REST v1 Traces** | ✅ DONE | `/api/v1/traces` - Basic query with service filter |
| **REST v1 Incidents** | ✅ DONE | `/api/v1/incidents` - Basic query |
| **Multi-tenancy** | ✅ DONE | X-Tenant-Id header enforcement |
| **Offset Pagination** | ✅ DONE | Limit parameter (1-1000 clamp) |
| **ClickHouse Integration** | ✅ DONE | Traces from ClickHouse |
| **PostgreSQL Integration** | ✅ DONE | Incidents from PostgreSQL |

### Not Yet Implemented ❌

Everything else from the original spec:
- v2 endpoints, GraphQL, cursor pagination, HATEOAS, RFC 7807, rate limiting, OpenAPI docs, deprecation headers, advanced filtering, metrics/alerts endpoints

---

## Requirements Structure

### Tier 1: MVP+ (Must-Have for Production)
Features required for production API launch

### Tier 2: Enhanced (Should-Have for Maturity)
Features needed for enterprise readiness

### Tier 3: Advanced (Nice-to-Have for Differentiation)
Features for competitive advantage

---

## Tier 1: MVP+ Requirements (Production Blockers)

### REQ-1.1: REST API v2 Core Endpoints

**Priority:** 🔴 CRITICAL  
**Effort:** 4 days  
**Dependencies:** None

**Description:**  
Implement v2 versions of core endpoints with modern response format.

**Endpoints:**
1. `GET /api/v2/traces` - Query traces with improved format
2. `GET /api/v2/incidents` - Query incidents with improved format

**Response Format Changes (v1 → v2):**

| Aspect | v1 (Current) | v2 (Required) |
|--------|--------------|---------------|
| **Structure** | Flat array | Nested object with `data` + `pagination` |
| **Field naming** | snake_case | camelCase |
| **Timestamps** | String (ClickHouse format) | ISO-8601 with timezone |
| **Pagination** | Implicit (limit only) | Explicit cursor + metadata |
| **Links** | None | HATEOAS `_links` section |

**Example v2 Response:**
```json
{
  "data": [
    {
      "traceId": "abc-123",
      "spanId": "span-456",
      "service": {
        "name": "auth-service",
        "environment": "production"
      },
      "operation": "POST /login",
      "timestamp": "2026-07-21T10:00:00Z",
      "duration": "15ms",
      "status": {
        "code": "OK",
        "isError": false
      },
      "_links": {
        "self": {"href": "/api/v2/traces/abc-123/spans/span-456"},
        "fullTrace": {"href": "/api/v2/traces/abc-123"}
      }
    }
  ],
  "pagination": {
    "cursor": "eyJpZCI6InNwYW4tNDU3In0=",
    "size": 20,
    "hasMore": true
  },
  "_links": {
    "self": {"href": "/api/v2/traces?size=20"},
    "next": {"href": "/api/v2/traces?cursor=eyJpZCI6InNwYW4tNDU3In0=&size=20"}
  }
}
```

**Acceptance Criteria:**
- [ ] Endpoints return v2 format with all required fields
- [ ] DTOs are type-safe (no raw maps)
- [ ] Timestamps are ISO-8601 format
- [ ] Integration tests pass
- [ ] Error responses are RFC 7807 format

---

### REQ-1.2: Cursor-Based Pagination

**Priority:** 🔴 CRITICAL  
**Effort:** 1 day  
**Dependencies:** REQ-1.1

**Description:**  
Replace offset pagination with cursor-based for stability and performance.

**Why Cursor > Offset:**
- **Stability:** Offset shifts when data inserted/deleted during pagination
- **Performance:** Cursor uses indexed columns (no full table scan)
- **Mobile-friendly:** Works with infinite scroll patterns
- **Consistency:** Snapshot isolation through cursor tokens

**Implementation:**

**Cursor Format:**
```
Base64(JSON({"id": "span-456", "ts": 1721472000000}))
→ eyJpZCI6InNwYW4tNDU2IiwidHMiOjE3MjE0NzIwMDAwMDB9
```

**SQL Pattern:**
```sql
-- First page (no cursor)
SELECT * FROM traces
WHERE tenant_id = ?
ORDER BY start_time DESC, span_id DESC
LIMIT 21;  -- Fetch size + 1 to detect hasMore

-- Next page (with cursor)
SELECT * FROM traces
WHERE tenant_id = ?
  AND (start_time, span_id) < (?, ?)  -- Cursor comparison
ORDER BY start_time DESC, span_id DESC
LIMIT 21;
```

**Required Indexes:**
```sql
-- Ensure composite index exists for cursor pagination
CREATE INDEX idx_traces_cursor ON nexus.traces (tenant_id, start_time DESC, span_id DESC);
CREATE INDEX idx_incidents_cursor ON incidents (detail->>'tenantId', opened_at DESC, incident_id DESC);
```

**Pagination Response:**
```json
{
  "pagination": {
    "cursor": "eyJpZCI6InNwYW4tNDU3In0=",  // Last item cursor
    "size": 20,                             // Items in this page
    "hasMore": true                         // More pages available
  }
}
```

**Acceptance Criteria:**
- [ ] Cursor pagination works forward
- [ ] Pagination stable under concurrent writes
- [ ] `hasMore` flag accurate
- [ ] Next cursor properly encoded
- [ ] Performance better than offset

---

### REQ-1.3: RFC 7807 Problem Details Error Format

**Priority:** 🔴 CRITICAL  
**Effort:** 1 day  
**Dependencies:** None

**Description:**  
Standardize all error responses using RFC 7807 Problem Details format.

**Current Error Response (Bad):**
```json
{
  "timestamp": "2026-07-21T10:30:00Z",
  "status": 500,
  "error": "Internal Server Error",
  "message": "No message available",
  "path": "/api/v1/traces"
}
```

**RFC 7807 Error Response (Required):**
```json
{
  "type": "https://api.nexusobserver.com/errors/trace-not-found",
  "title": "Trace Not Found",
  "status": 404,
  "detail": "Trace abc-123 does not exist for tenant tenant-456",
  "instance": "/api/v2/traces/abc-123",
  "traceId": "abc-123",
  "tenantId": "tenant-456"
}
```

**Required Error Types:**

| HTTP Status | Error Type URI | Use Case |
|-------------|----------------|----------|
| 400 | `/errors/validation-failed` | Invalid request parameters |
| 401 | `/errors/authentication-required` | Missing or invalid credentials |
| 403 | `/errors/authorization-failed` | Insufficient permissions |
| 404 | `/errors/resource-not-found` | Trace/incident not found |
| 429 | `/errors/rate-limit-exceeded` | Too many requests |
| 500 | `/errors/internal-error` | Unexpected server error |
| 503 | `/errors/service-unavailable` | Dependency (ClickHouse/Postgres) down |

**Error Documentation Endpoint:**
```
GET https://api.nexusobserver.com/errors/trace-not-found
→ Returns HTML documentation for this error type
```

**Acceptance Criteria:**
- [ ] All endpoints return RFC 7807 on error
- [ ] Error types documented at `/errors/{type}`
- [ ] Custom fields included per error type
- [ ] `type` URI returns valid documentation
- [ ] Integration tests cover all error scenarios

---

### REQ-1.4: API Versioning with Deprecation Headers

**Priority:** 🔴 CRITICAL  
**Effort:** 0.5 days  
**Dependencies:** REQ-1.1

**Description:**  
Add deprecation headers to v1 endpoints to signal migration to v2.

**Required Headers on v1 Responses:**
```http
Deprecation: true
Sunset: Sat, 01 Jul 2027 00:00:00 GMT
Link: </api/v2/traces>; rel="successor-version"
Warning: 299 - "API v1 is deprecated. Migrate to v2 by 2027-07-01"
```

**Implementation:**
- Interceptor adds headers to all `/api/v1/*` responses
- Sunset date: 12 months from v2 launch
- Link header points to equivalent v2 endpoint

**Sunset Process:**
- **T-90 days:** Email notifications to API consumers
- **T-60 days:** Log warnings for v1 usage
- **T-30 days:** Soft rate limit v1 (lower quotas)
- **T-14 days:** Final migration notice
- **T-0 days:** v1 endpoints return 410 Gone

**410 Gone Response (After Sunset):**
```json
{
  "type": "https://api.nexusobserver.com/errors/api-version-sunset",
  "title": "API Version No Longer Available",
  "status": 410,
  "detail": "API v1 was sunset on 2027-07-01. Please use v2.",
  "instance": "/api/v1/traces",
  "successorVersion": "/api/v2/traces"
}
```

**Acceptance Criteria:**
- [ ] All v1 responses include deprecation headers
- [ ] Headers follow RFC 8594 format
- [ ] Link header points to correct v2 endpoint
- [ ] Sunset enforcement automated
- [ ] Migration guide published

---

### REQ-1.5: Rate Limiting per Tenant

**Priority:** 🔴 CRITICAL  
**Effort:** 1 day  
**Dependencies:** None

**Description:**  
Implement Redis-backed rate limiting to prevent abuse and ensure fair usage.

**Rate Limits by Plan:**

| Plan | Requests/Minute | Burst | Storage/Day |
|------|-----------------|-------|-------------|
| FREE | 100 | 120 | 1 GB |
| PRO | 1,000 | 1,200 | 10 GB |
| ENTERPRISE | 10,000 | 12,000 | Unlimited |

**Rate Limit Headers:**
```http
X-RateLimit-Limit: 1000
X-RateLimit-Remaining: 847
X-RateLimit-Reset: 1721472060
```

**429 Too Many Requests Response:**
```http
HTTP/1.1 429 Too Many Requests
Retry-After: 42
Content-Type: application/problem+json

{
  "type": "https://api.nexusobserver.com/errors/rate-limit-exceeded",
  "title": "Rate Limit Exceeded",
  "status": 429,
  "detail": "You have exceeded your rate limit of 1000 requests per minute",
  "retryAfter": 42,
  "limit": 1000,
  "plan": "PRO"
}
```

**Implementation:**
- Token bucket algorithm with Redis
- Per-tenant tracking: `rate_limit:{tenantId}:{minute}`
- Expiry: 1 minute
- Headers in every response

**Acceptance Criteria:**
- [ ] Rate limits enforced per tenant
- [ ] Limits differ by plan
- [ ] Headers present in all responses
- [ ] 429 error with Retry-After
- [ ] Load tests verify limits
- [ ] Burst tolerance works

---

### REQ-1.6: OpenAPI 3.0 Documentation

**Priority:** 🟡 HIGH  
**Effort:** 1 day  
**Dependencies:** REQ-1.1, REQ-1.3

**Description:**  
Generate OpenAPI 3.0 specification and provide Swagger UI for API exploration.

**Endpoints:**
- **Swagger UI:** `GET /swagger-ui.html`
- **OpenAPI JSON:** `GET /v3/api-docs`
- **OpenAPI YAML:** `GET /v3/api-docs.yaml`

**Required Sections:**
1. **Info:** Title, version, description, contact, license
2. **Servers:** Production, staging, local
3. **Security:** Bearer JWT, API key
4. **Paths:** All endpoints with:
   - Parameters (path, query, header)
   - Request body schemas
   - Response schemas (200, 400, 429, 500)
   - Examples for each
5. **Components:**
   - Schemas (DTOs)
   - Security schemes
   - Reusable parameters

**Example Annotation:**
```java
@Tag(name = "Traces v2", description = "Query distributed traces")
@Operation(
    summary = "Get traces",
    description = "Query traces with cursor-based pagination",
    responses = {
        @ApiResponse(responseCode = "200", description = "Success",
            content = @Content(schema = @Schema(implementation = TraceResponsePage.class))),
        @ApiResponse(responseCode = "429", description = "Rate limit exceeded",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    }
)
@GetMapping("/api/v2/traces")
public ResponseEntity<PaginatedResponse<TraceResponseV2>> getTraces(...) { }
```

**Acceptance Criteria:**
- [ ] Swagger UI accessible and functional
- [ ] OpenAPI spec includes all endpoints
- [ ] Try-it-out feature works
- [ ] Examples provided for each endpoint
- [ ] Schema validation passes
- [ ] Code generation works (openapi-generator)

---

## Tier 2: Enhanced Requirements (Enterprise Features)

### REQ-2.1: GraphQL Endpoint

**Priority:** 🟡 HIGH  
**Effort:** 3 days  
**Dependencies:** REQ-1.1

**Description:**  
Provide GraphQL endpoint for client-driven queries and relationship traversal.

**Endpoint:** `POST /graphql`  
**GraphiQL UI:** `GET /graphiql`

**Core Schema:**
```graphql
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
}

type Trace {
  traceId: ID!
  spanId: ID!
  service: ServiceInfo!
  operation: String!
  timestamp: DateTime!
  duration: Duration!
  status: StatusInfo!
  
  # Relationships (auto-resolved)
  relatedIncidents: [Incident!]!
  relatedAlerts: [Alert!]!
}

type TraceConnection {
  edges: [TraceEdge!]!
  pageInfo: PageInfo!
}
```

**Features:**
- Relay-style cursor pagination
- DataLoader for N+1 prevention
- Field-level authorization
- Query complexity limits
- Introspection enabled

**Acceptance Criteria:**
- [ ] GraphiQL UI accessible
- [ ] Basic queries work
- [ ] Relationship traversal works (no N+1)
- [ ] Pagination works
- [ ] Performance meets REST API benchmarks

---

### REQ-2.2: HATEOAS Hypermedia Links

**Priority:** 🟡 MEDIUM  
**Effort:** 1 day  
**Dependencies:** REQ-1.1

**Description:**  
Add `_links` section to all v2 responses for discoverability.

**Link Relations:**

| Relation | Description | Example |
|----------|-------------|---------|
| `self` | Current resource | `/api/v2/traces/abc-123` |
| `next` | Next page | `/api/v2/traces?cursor=...` |
| `prev` | Previous page | `/api/v2/traces?cursor=...` |
| `relatedIncidents` | Related incidents | `/api/v2/incidents?traceId=abc-123` |
| `relatedAlerts` | Related alerts | `/api/v2/alerts?traceId=abc-123` |
| `tenant` | Tenant resource | `/api/v2/tenants/tenant-123` |

**Example:**
```json
{
  "traceId": "abc-123",
  "_links": {
    "self": {"href": "/api/v2/traces/abc-123"},
    "relatedIncidents": {"href": "/api/v2/incidents?traceId=abc-123"},
    "tenant": {"href": "/api/v2/tenants/tenant-123"}
  }
}
```

**Acceptance Criteria:**
- [ ] All v2 responses include `_links`
- [ ] Links are valid and clickable
- [ ] Pagination links work
- [ ] Tests verify link correctness

---

### REQ-2.3: Missing v1 Endpoints (Metrics & Alerts)

**Priority:** 🟡 MEDIUM  
**Effort:** 1 day  
**Dependencies:** None

**Description:**  
Complete v1 API with metrics and alerts endpoints.

**Endpoints:**
1. `GET /api/v1/metrics` - Query time-series metrics
2. `GET /api/v1/alerts` - Query alerts

**Metrics Endpoint:**
```
GET /api/v1/metrics?tenant_id=tenant-123&metric_name=cpu.usage&service=api&limit=100

Response: [
  {
    "tenant_id": "tenant-123",
    "metric_name": "cpu.usage",
    "service_name": "api",
    "timestamp": 1721472000000,
    "value": 0.65
  }
]
```

**Alerts Endpoint:**
```
GET /api/v1/alerts?tenant_id=tenant-123&status=FIRING&limit=100

Response: [
  {
    "alert_id": "alert-123",
    "severity": "HIGH",
    "status": "FIRING",
    "title": "High CPU Usage",
    "fired_at": 1721472000000
  }
]
```

**Acceptance Criteria:**
- [ ] Endpoints return data
- [ ] Filtering works
- [ ] Deprecation headers present
- [ ] Integration tests pass

---

### REQ-2.4: v2 Metrics & Alerts Endpoints

**Priority:** 🟡 MEDIUM  
**Effort:** 1.5 days  
**Dependencies:** REQ-2.3, REQ-1.1

**Description:**  
v2 versions with modern format, cursor pagination, HATEOAS.

**Endpoints:**
1. `GET /api/v2/metrics` - Time-series data with aggregations
2. `GET /api/v2/alerts` - Alerts with relationships

**Features:**
- Time range filtering (startTime, endTime)
- Aggregation support (avg, sum, min, max, p50, p95, p99)
- Cursor pagination
- HATEOAS links
- ISO-8601 timestamps

**Acceptance Criteria:**
- [ ] v2 format with all features
- [ ] Aggregation works correctly
- [ ] Time range filtering works
- [ ] Integration tests pass

---

## Tier 3: Advanced Requirements (Competitive Differentiation)

### REQ-3.1: GraphQL Subscriptions (WebSocket)

**Priority:** 🟢 LOW  
**Effort:** 2 days  
**Dependencies:** REQ-2.1

**Description:**  
Real-time updates via GraphQL subscriptions over WebSocket.

**Schema:**
```graphql
type Subscription {
  incidentUpdated(tenantId: ID!): Incident!
  alertFired(tenantId: ID!, severity: Severity): Alert!
  traceAdded(tenantId: ID!, service: String): Trace!
}
```

**Use Case:**
Real-time dashboards, live incident feeds.

---

### REQ-3.2: Advanced Query DSL

**Priority:** 🟢 LOW  
**Effort:** 3 days  
**Dependencies:** REQ-1.1

**Description:**  
Elasticsearch-style query DSL for complex filtering.

**Example:**
```json
POST /api/v2/traces/search
{
  "query": {
    "bool": {
      "must": [
        {"term": {"service": "auth-service"}},
        {"range": {"duration": {"gte": "100ms"}}}
      ],
      "should": [
        {"term": {"status": "ERROR"}}
      ]
    }
  }
}
```

---

### REQ-3.3: Client SDK Generation

**Priority:** 🟢 LOW  
**Effort:** 2 days  
**Dependencies:** REQ-1.6

**Description:**  
Auto-generate client SDKs from OpenAPI spec.

**Languages:**
- Java (Spring RestTemplate / WebClient)
- Python (requests / httpx)
- TypeScript (axios / fetch)
- Go (net/http)

**Distribution:**
- Maven Central (Java)
- PyPI (Python)
- npm (TypeScript)
- Go modules

---

## Implementation Priority Matrix

### Phase 1: Foundation (Week 1-2)
**Goal:** Get v2 working  
**Effort:** 8 days

```
REQ-1.1 (v2 Core Endpoints)      [████████████████████] 4 days
REQ-1.2 (Cursor Pagination)      [████] 1 day
REQ-1.3 (RFC 7807 Errors)        [████] 1 day
REQ-1.4 (Deprecation Headers)    [██] 0.5 days
REQ-2.3 (Missing v1 Endpoints)   [████] 1 day
REQ-2.4 (v2 Metrics & Alerts)    [██████] 1.5 days
```

### Phase 2: Enterprise (Week 3-4)
**Goal:** Add GraphQL and polish  
**Effort:** 7 days

```
REQ-2.1 (GraphQL)                [████████████] 3 days
REQ-1.5 (Rate Limiting)          [████] 1 day
REQ-1.6 (OpenAPI Docs)           [████] 1 day
REQ-2.2 (HATEOAS Links)          [████] 1 day
Integration Testing              [████] 1 day
```

### Phase 3: Production (Week 5-6)
**Goal:** Security, monitoring, optimization  
**Effort:** 5 days

```
Security Hardening               [████] 1 day
Performance Optimization         [████] 1 day
Monitoring & Alerting            [████] 1 day
Documentation & Migration Guide  [████] 1 day
Final Testing & Deployment       [████] 1 day
```

---

## Non-Functional Requirements

### Performance

| Metric | Target | Measurement |
|--------|--------|-------------|
| **Throughput** | 1,000 req/sec sustained | k6 load test |
| **Latency P95** | <500ms | Prometheus |
| **Latency P99** | <1000ms | Prometheus |
| **Error Rate** | <1% | Prometheus |
| **Availability** | 99.9% | Uptime monitoring |

### Security

| Requirement | Implementation |
|-------------|----------------|
| **Authentication** | JWT Bearer token + API key |
| **Authorization** | Role-based access control (RBAC) |
| **Transport** | TLS 1.3 only |
| **CORS** | Whitelist approved origins |
| **Rate Limiting** | Per-tenant quotas |
| **Input Validation** | Bean Validation (@Valid) |
| **SQL Injection** | Parameterized queries only |

### Scalability

| Dimension | Target | Strategy |
|-----------|--------|----------|
| **Tenants** | 10,000+ | Multi-tenant data isolation |
| **Traces/day** | 100M+ | ClickHouse columnar storage |
| **Concurrent Users** | 1,000+ | Horizontal pod autoscaling |
| **API Instances** | 10+ | Stateless, load balanced |

---

## Success Criteria

### Sprint 1 Complete
- [ ] 4 v2 endpoints working (traces, incidents, metrics, alerts)
- [ ] RFC 7807 errors
- [ ] Cursor pagination
- [ ] Deprecation headers on v1
- [ ] API completeness: 15% → 60%

### Sprint 2 Complete
- [ ] GraphQL endpoint working
- [ ] Rate limiting enforced
- [ ] OpenAPI documentation
- [ ] HATEOAS links
- [ ] API completeness: 60% → 85%

### Sprint 3 Complete
- [ ] All tests passing
- [ ] Performance targets met
- [ ] Security hardened
- [ ] Monitoring dashboards live
- [ ] API completeness: 85% → 100%

### Production Launch
- [ ] 95% adoption of v2 within 3 months
- [ ] <1% error rate
- [ ] P99 latency <1s
- [ ] Zero security incidents
- [ ] v1 sunset process automated

---

## Appendix A: API Versioning Policy

### Version Lifecycle

```
v1: CURRENT → DEPRECATED → SUNSET → REMOVED
    (Now)     (+0 months)   (+12m)   (+13m)

v2: BETA → CURRENT → ...
    (Now)  (+2 weeks)
```

### Breaking Changes Definition

A breaking change is any change that:
- Removes or renames a field
- Changes field type
- Changes response structure
- Removes an endpoint
- Changes authentication scheme
- Changes rate limits (downward)

### Non-Breaking Changes

Can be added to existing version:
- New optional fields
- New endpoints
- New query parameters (optional)
- Bug fixes
- Performance improvements

---

## Appendix B: Testing Strategy

### Unit Tests
- DTO serialization/deserialization
- Cursor encoding/decoding
- Link generation
- Error response formatting
- Input validation

### Integration Tests
- v2 endpoints return correct format
- Cursor pagination works
- GraphQL queries execute
- Rate limiting enforced
- RFC 7807 errors returned

### Performance Tests
- k6 load tests (1000 req/sec)
- Latency benchmarks (P95, P99)
- Memory leak detection
- Connection pool stress testing

### Security Tests
- JWT validation
- API key authentication
- SQL injection attempts
- XSS prevention
- CORS enforcement

---

## Appendix C: Migration Guide Template

**For Each Endpoint:**

1. **v1 Request Example**
2. **v2 Request Example**
3. **Response Diff**
4. **Code Sample (Before/After)**
5. **Breaking Changes**
6. **Migration Checklist**

**Example:**

### Migrating GET /traces

#### v1 Request
```
GET /api/v1/traces?tenant_id=tenant-123&offset=20&limit=10
```

#### v2 Request
```
GET /api/v2/traces?tenantId=tenant-123&size=10&cursor=eyJpZCI6IjEyMyJ9
```

#### Response Changes
- `trace_id` → `traceId` (camelCase)
- `start_time` → `timestamp` (ISO-8601)
- Wrapped in `data` array
- Added `pagination` object
- Added `_links` object

#### Migration Checklist
- [ ] Update base URL
- [ ] Change parameter names (snake_case → camelCase)
- [ ] Update response parsing
- [ ] Implement cursor pagination loop
- [ ] Handle HATEOAS links
- [ ] Parse ISO-8601 timestamps
- [ ] Update error handling (RFC 7807)

---

**Document Owner:** Platform Team  
**Last Updated:** 2026-07-21  
**Next Review:** End of Sprint 1 (Day 8)  
**Approval:** Pending architecture review
