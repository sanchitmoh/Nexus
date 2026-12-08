# NexusObserver API - Current State vs Planned Architecture

**Date:** 2026-07-21  
**Version:** 1.0  
**Status:** Gap Analysis Complete

---

## Executive Summary

The NexusObserver query API is in **minimal viable state** with only 2 REST endpoints implemented. The planned architecture included comprehensive REST + GraphQL capabilities with advanced features, but the current implementation is a basic foundation.

### Quick Comparison

| Feature | Planned | Current | Status |
|---------|---------|---------|--------|
| **REST API** | ✅ Full CRUD | ⚠️ 2 GET endpoints only | **20% Complete** |
| **API Versions** | v1 + v2 | v1 only | **50% Complete** |
| **GraphQL** | ✅ Full schema | ❌ Not implemented | **0% Complete** |
| **Pagination** | Cursor-based + Offset | Offset only | **50% Complete** |
| **HATEOAS** | ✅ Hypermedia links | ❌ No links | **0% Complete** |
| **Error Handling** | RFC 7807 Problem Details | Simple exceptions | **0% Complete** |
| **Response Format** | Nested + camelCase | Flat + snake_case | **50% Complete** |
| **Deprecation Headers** | ✅ Sunset, Link, Warning | ❌ None | **0% Complete** |
| **Filtering** | Advanced query DSL | Service name only | **10% Complete** |
| **Rate Limiting** | Per-tenant quotas | ❌ None | **0% Complete** |
| **API Documentation** | OpenAPI 3.0 + GraphQL SDL | ❌ None | **0% Complete** |

**Overall API Completeness:** **~15%**

---

## Current Implementation Deep Dive

### 1. Query Controller Analysis

**File:** `services/query-api/src/main/java/com/nexus/query/QueryController.java`

```java
@RestController
public class QueryController {
    
    // ENDPOINT 1: Get Traces
    @GetMapping("/api/v1/traces")
    public List<Map<String, Object>> traces(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestParam(required = false) String service,
            @RequestParam(defaultValue = "100") int limit) {
        // Simple ClickHouse query with tenant + optional service filter
        // Returns raw JDBC result maps
    }
    
    // ENDPOINT 2: Get Incidents
    @GetMapping("/api/v1/incidents")
    public List<Map<String, Object>> incidents(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestParam(defaultValue = "100") int limit) {
        // Simple PostgreSQL query
        // Returns raw JDBC result maps
    }
}
```

### What's Good ✅

1. **Multi-tenancy**: X-Tenant-Id header enforced at API boundary
2. **Dual storage**: Separate queries to ClickHouse (traces) and PostgreSQL (incidents)
3. **Basic filtering**: Service name filter for traces
4. **Limit clamping**: Prevents excessive result sets (1-1000 range)
5. **Simple and functional**: Does what it needs to for MVP

### What's Missing ❌

1. **No v2 endpoints** - Only v1 exists
2. **No POST/PUT/DELETE** - Read-only API
3. **No pagination metadata** - No total count, no cursor, no "next" links
4. **Raw JDBC maps** - Not proper DTOs with type safety
5. **No HATEOAS links** - No `_links` section in responses
6. **No error handling** - Throws raw Spring exceptions
7. **No validation** - Request params not validated
8. **No rate limiting** - Unbounded requests per tenant
9. **No OpenAPI docs** - No `/swagger-ui` or `/api-docs`
10. **No GraphQL** - Separate layer entirely missing

---

## Planned Architecture (From Documentation)

### REST API - Full Feature Matrix

#### v1 Endpoints (Legacy - To Be Deprecated)

```
GET  /api/v1/traces         - Offset pagination, snake_case, Unix timestamps
GET  /api/v1/incidents      - Offset pagination, flat structure
GET  /api/v1/metrics        - NOT IMPLEMENTED ❌
POST /api/v1/queries        - NOT IMPLEMENTED ❌
GET  /api/v1/alerts         - NOT IMPLEMENTED ❌
```

**v1 Response Format:**
```json
{
  "events": [...],
  "total": 150,
  "offset": 0,
  "limit": 10
}
```

**Features:**
- Deprecation headers: `Deprecation: true`, `Sunset`, `Link`, `Warning`
- Backward compatibility until 2027-07-01
- Simple error responses

#### v2 Endpoints (Current - Recommended)

```
GET    /api/v2/traces       - NOT IMPLEMENTED ❌
GET    /api/v2/incidents    - NOT IMPLEMENTED ❌
GET    /api/v2/metrics      - NOT IMPLEMENTED ❌
GET    /api/v2/alerts       - NOT IMPLEMENTED ❌
POST   /api/v2/queries      - NOT IMPLEMENTED ❌
GET    /api/v2/health       - NOT IMPLEMENTED ❌
GET    /api/v2/tenants/{id} - NOT IMPLEMENTED ❌
```

**v2 Response Format:**
```json
{
  "data": [
    {
      "eventId": "evt-123",
      "tenantId": "tenant-123",
      "timestamp": "2026-07-20T10:00:00Z",  // ISO-8601
      "type": "user.login",
      "severity": "INFO",
      "source": {
        "system": "auth-service",
        "instance": "auth-01"
      },
      "payload": {"user": "alice"},
      "_links": {
        "self": {"href": "/api/v2/events/evt-123"},
        "relatedAlerts": {"href": "/api/v2/alerts?eventId=evt-123"}
      }
    }
  ],
  "pagination": {
    "nextCursor": "eyJpZCI6ImV2dC0xMjMifQ==",  // Base64 cursor
    "size": 10,
    "hasMore": true
  },
  "_links": {
    "next": {"href": "/api/v2/events?cursor=...&size=10"},
    "self": {"href": "/api/v2/events?size=10"}
  }
}
```

**Features:**
- Cursor-based pagination (infinite scroll friendly)
- HATEOAS links for discoverability
- Nested objects (camelCase)
- ISO-8601 timestamps with timezone
- RFC 7807 error responses

### GraphQL API - Full Schema

**Endpoint:** `POST /graphql` ❌ NOT IMPLEMENTED

**Planned Schema:**
```graphql
type Query {
  traces(
    tenantId: ID!
    service: String
    startTime: DateTime
    endTime: DateTime
    limit: Int = 20
    cursor: String
  ): TraceConnection!
  
  incidents(
    tenantId: ID!
    severity: Severity
    state: IncidentState
    limit: Int = 20
    cursor: String
  ): IncidentConnection!
  
  metrics(
    tenantId: ID!
    metricName: String!
    aggregation: Aggregation!
    interval: Duration!
    timeRange: TimeRange!
  ): [MetricDataPoint!]!
  
  alerts(
    tenantId: ID!
    status: AlertStatus
    priority: Priority
  ): [Alert!]!
}

type Trace {
  traceId: ID!
  spanId: ID!
  serviceName: String!
  operationName: String!
  startTime: DateTime!
  duration: Duration!
  statusCode: String!
  error: Boolean!
  tags: [Tag!]!
  relatedIncidents: [Incident!]!  # Relationship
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
  rootCauseTraces: [Trace!]!      # Relationship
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
```

**GraphQL Advantages:**
1. **Client-driven queries**: Request only needed fields
2. **Relationship traversal**: `trace.relatedIncidents` without N+1 queries
3. **Type safety**: Schema validation at request time
4. **Introspection**: Self-documenting API
5. **Batching**: Multiple resources in one request

---

## Feature-by-Feature Gap Analysis

### 1. API Versioning

**Planned:**
- v1 endpoints with deprecation headers
- v2 endpoints with improved format
- Automated sunset process
- Client migration guides

**Current:**
- ✅ v1 endpoints exist (`/api/v1/traces`, `/api/v1/incidents`)
- ❌ No v2 endpoints
- ❌ No deprecation headers on v1
- ❌ No sunset enforcement
- ⚠️ **Strategy documented but not implemented**

**Gap:** 50% - Structure exists, headers missing

---

### 2. Cursor-Based Pagination

**Planned:**
```
GET /api/v2/traces?cursor=eyJpZCI6MTIzfQ&size=10

Response:
{
  "data": [...],
  "pagination": {
    "nextCursor": "eyJpZCI6MTM0fQ",
    "hasMore": true
  }
}
```

**Current:**
```
GET /api/v1/traces?limit=100

Response: [ {...}, {...} ]  // No pagination metadata
```

**Gap:** 100% - Completely missing

**Why Cursor > Offset:**
- **Stability**: Offset shifts when data inserted/deleted
- **Performance**: Cursor uses indexed columns (no OFFSET scan)
- **Infinite scroll**: Mobile-friendly pagination
- **Consistency**: Snapshot isolation with cursor tokens

---

### 3. HATEOAS Links

**Planned:**
```json
{
  "eventId": "evt-123",
  "_links": {
    "self": {"href": "/api/v2/events/evt-123"},
    "relatedAlerts": {"href": "/api/v2/alerts?eventId=evt-123"},
    "tenant": {"href": "/api/v2/tenants/tenant-123"}
  }
}
```

**Current:**
```json
{
  "event_id": "evt-123",
  "tenant_id": "tenant-123"
  // No _links at all
}
```

**Gap:** 100% - Completely missing

**HATEOAS Benefits:**
- **Discoverability**: Clients don't hardcode URLs
- **Evolvability**: Change URLs without breaking clients
- **Self-documentation**: Available actions in response
- **State machines**: Indicate valid state transitions

---

### 4. RFC 7807 Error Handling

**Planned:**
```json
HTTP/1.1 404 Not Found
Content-Type: application/problem+json

{
  "type": "https://api.nexusobserver.com/errors/trace-not-found",
  "title": "Trace Not Found",
  "status": 404,
  "detail": "Trace evt-123 does not exist for tenant tenant-456",
  "instance": "/api/v2/traces/evt-123",
  "traceId": "evt-123",
  "tenantId": "tenant-456"
}
```

**Current:**
```json
HTTP/1.1 500 Internal Server Error

{
  "timestamp": "2026-07-21T10:30:00Z",
  "status": 500,
  "error": "Internal Server Error",
  "message": "No message available",
  "path": "/api/v1/traces"
}
```

**Gap:** 100% - Using default Spring Boot error format

**RFC 7807 Benefits:**
- **Machine-readable**: Clients can programmatically handle errors
- **Consistent**: Same structure across all errors
- **Rich context**: Custom fields per error type
- **Linkable**: `type` URI provides error documentation

---

### 5. GraphQL API

**Planned:** Full GraphQL endpoint at `/graphql` with:
- Schema with 10+ types
- Relationship traversal
- Field-level authorization
- DataLoader batching
- Subscription support (WebSocket)

**Current:** ❌ Nothing implemented

**Gap:** 100% - Completely missing

**Implementation Requirements:**
1. Add `spring-boot-starter-graphql` dependency
2. Create GraphQL schema files (`schema.graphqls`)
3. Implement resolvers (`@QueryMapping`, `@SchemaMapping`)
4. Add DataLoader for N+1 prevention
5. Configure GraphiQL UI for testing
6. Implement field-level security

**Estimated Effort:** 5-7 days for full implementation

---

### 6. Rate Limiting

**Planned:**
- Per-tenant rate limits (FREE: 100 req/min, PRO: 1000 req/min)
- Redis-backed token bucket
- `X-RateLimit-*` headers in responses
- 429 responses with Retry-After

**Current:** ❌ None - Unlimited requests

**Gap:** 100%

**Security Risk:** High - API can be overwhelmed by single tenant

---

### 7. OpenAPI Documentation

**Planned:**
- Swagger UI at `/swagger-ui`
- OpenAPI 3.0 spec at `/v3/api-docs`
- Interactive testing
- Code generation support

**Current:** ❌ None

**Gap:** 100%

**Implementation:** Add `springdoc-openapi-starter-webmvc-ui` dependency

---

## Comparison Table: Detailed

| Feature | Planned Spec | Current Implementation | Gap % | Priority |
|---------|-------------|------------------------|-------|----------|
| **REST v1 Endpoints** | | | | |
| GET /api/v1/traces | ✅ Documented | ✅ Implemented | 0% | ✅ DONE |
| GET /api/v1/incidents | ✅ Documented | ✅ Implemented | 0% | ✅ DONE |
| GET /api/v1/metrics | ✅ Documented | ❌ Missing | 100% | 🟡 MEDIUM |
| GET /api/v1/alerts | ✅ Documented | ❌ Missing | 100% | 🟡 MEDIUM |
| **REST v2 Endpoints** | | | | |
| GET /api/v2/traces | ✅ Documented | ❌ Missing | 100% | 🔴 HIGH |
| GET /api/v2/incidents | ✅ Documented | ❌ Missing | 100% | 🔴 HIGH |
| GET /api/v2/metrics | ✅ Documented | ❌ Missing | 100% | 🟡 MEDIUM |
| GET /api/v2/alerts | ✅ Documented | ❌ Missing | 100% | 🟡 MEDIUM |
| **GraphQL** | | | | |
| POST /graphql | ✅ Full schema | ❌ Missing | 100% | 🟡 MEDIUM |
| GraphQL subscriptions | ✅ Planned | ❌ Missing | 100% | 🟢 LOW |
| **Pagination** | | | | |
| Offset pagination | ✅ v1 format | ✅ Works | 0% | ✅ DONE |
| Cursor pagination | ✅ v2 format | ❌ Missing | 100% | 🔴 HIGH |
| Pagination metadata | total, offset, limit | ❌ Missing | 100% | 🔴 HIGH |
| **HATEOAS** | | | | |
| _links in responses | ✅ v2 format | ❌ Missing | 100% | 🟡 MEDIUM |
| Hypermedia controls | ✅ Planned | ❌ Missing | 100% | 🟢 LOW |
| **Error Handling** | | | | |
| RFC 7807 format | ✅ Documented | ❌ Missing | 100% | 🔴 HIGH |
| Error type URIs | ✅ Planned | ❌ Missing | 100% | 🟡 MEDIUM |
| **Deprecation** | | | | |
| Deprecation headers | ✅ v1 | ❌ Missing | 100% | 🔴 HIGH |
| Sunset enforcement | ✅ Planned | ❌ Missing | 100% | 🟡 MEDIUM |
| **Response Format** | | | | |
| camelCase (v2) | ✅ Planned | ❌ Using snake_case | 100% | 🔴 HIGH |
| Nested objects (v2) | ✅ Planned | ❌ Flat maps | 100% | 🔴 HIGH |
| ISO-8601 timestamps | ✅ v2 | ❌ Unix epoch strings | 100% | 🔴 HIGH |
| **Security** | | | | |
| Rate limiting | ✅ Planned | ❌ Missing | 100% | 🔴 HIGH |
| API key validation | ✅ Planned | ❌ Missing | 100% | 🔴 HIGH |
| Request validation | ✅ Planned | ⚠️ Basic | 70% | 🟡 MEDIUM |
| **Documentation** | | | | |
| OpenAPI 3.0 spec | ✅ Planned | ❌ Missing | 100% | 🟡 MEDIUM |
| Swagger UI | ✅ Planned | ❌ Missing | 100% | 🟡 MEDIUM |
| GraphQL SDL | ✅ Planned | ❌ Missing | 100% | 🟢 LOW |

---

## Why These Gaps Matter

### Business Impact

1. **v2 Missing = Migration Blocker**
   - Cannot deprecate v1
   - Clients stuck on legacy format
   - No path to modern API patterns

2. **No GraphQL = Mobile Friction**
   - Over-fetching on mobile networks
   - Multiple round trips for related data
   - Poor offline-first experience

3. **No Cursor Pagination = Scale Issues**
   - Offset pagination breaks with writes
   - Poor performance on deep pages
   - Mobile infinite scroll not supported

4. **No Rate Limiting = Security Risk**
   - Single tenant can overwhelm system
   - No protection against abuse
   - Cost overruns on infrastructure

5. **No RFC 7807 = Poor DX**
   - Generic error messages
   - Clients can't handle errors programmatically
   - Increased support burden

### Technical Debt

1. **Raw JDBC Maps = Fragile**
   - No type safety
   - Easy to break with schema changes
   - Hard to test

2. **No OpenAPI = Integration Friction**
   - Developers guess at API contracts
   - No code generation
   - API changes break clients silently

3. **No HATEOAS = Tight Coupling**
   - Clients hardcode URLs
   - API evolution breaks clients
   - Version transitions difficult

---

## Root Cause Analysis

### Why is the API so minimal?

**Hypothesis 1: MVP Phase**
- Project focused on backend pipeline first
- API was "just enough" for testing
- Full API layer deferred to later phase

**Hypothesis 2: Documentation-First Approach**
- Strategy documented before implementation
- Implementation fell behind documentation
- Gap widened over time

**Hypothesis 3: Priority Shifts**
- Core ingestion/streaming took precedence
- AI features prioritized over API polish
- Query API never got dedicated sprint

**Most Likely:** Combination of all three. Backend-heavy project with API as thin layer.

---

## Recommendations

### Immediate Actions (This Week)

1. **Add v2 traces endpoint** - Highest value, unblocks migration
2. **Add deprecation headers to v1** - Easy win, shows maturity
3. **Add RFC 7807 error handler** - Improves DX dramatically

### Short-Term (Next Sprint)

1. **Complete v2 endpoints** (traces, incidents, metrics, alerts)
2. **Add cursor pagination**
3. **Add rate limiting**
4. **Add OpenAPI docs**

### Medium-Term (Next Month)

1. **GraphQL implementation**
2. **HATEOAS links**
3. **Advanced filtering**
4. **WebSocket subscriptions**

### Long-Term (Next Quarter)

1. **API gateway integration** (Kong)
2. **API versioning automation**
3. **Client SDK generation**
4. **Developer portal**

---

## Success Criteria

### Phase 1: v2 REST Complete
- [ ] 4 v2 endpoints implemented (traces, incidents, metrics, alerts)
- [ ] Cursor pagination working
- [ ] RFC 7807 errors
- [ ] Deprecation headers on v1
- [ ] OpenAPI documentation

**Measure:** API completeness from 15% → 60%

### Phase 2: GraphQL + Polish
- [ ] GraphQL endpoint working
- [ ] DataLoader batching implemented
- [ ] Rate limiting enforced
- [ ] HATEOAS links in v2 responses
- [ ] Integration tests for all endpoints

**Measure:** API completeness from 60% → 85%

### Phase 3: Production Ready
- [ ] Swagger UI accessible
- [ ] Client SDK published (Java, Python, TypeScript)
- [ ] API monitoring dashboards
- [ ] v1 sunset process automated
- [ ] Developer portal live

**Measure:** API completeness from 85% → 100%

---

## Appendix: Code Samples

### Current v1 Trace Response (Actual)

```json
GET /api/v1/traces?service=auth-service&limit=2

[
  {
    "tenant_id": "tenant-123",
    "trace_id": "abc-123",
    "span_id": "span-456",
    "service_name": "auth-service",
    "operation_name": "POST /login",
    "start_time": "2026-07-21 10:00:00",
    "duration_ns": 15000000,
    "status_code": "OK",
    "error": null
  },
  {
    "tenant_id": "tenant-123",
    "trace_id": "abc-124",
    "span_id": "span-457",
    "service_name": "auth-service",
    "operation_name": "GET /verify",
    "start_time": "2026-07-21 10:00:05",
    "duration_ns": 8000000,
    "status_code": "OK",
    "error": null
  }
]
```

### Planned v2 Trace Response (Target)

```json
GET /api/v2/traces?service=auth-service&size=2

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
        "self": {
          "href": "/api/v2/traces/abc-123/spans/span-456"
        },
        "fullTrace": {
          "href": "/api/v2/traces/abc-123"
        },
        "relatedIncidents": {
          "href": "/api/v2/incidents?traceId=abc-123"
        }
      }
    }
  ],
  "pagination": {
    "cursor": "eyJpZCI6InNwYW4tNDU3In0=",
    "size": 2,
    "hasMore": true
  },
  "_links": {
    "self": {
      "href": "/api/v2/traces?service=auth-service&size=2"
    },
    "next": {
      "href": "/api/v2/traces?service=auth-service&size=2&cursor=eyJpZCI6InNwYW4tNDU3In0="
    }
  }
}
```

---

**Document Owner:** Platform Team  
**Last Updated:** 2026-07-21  
**Next Review:** After v2 implementation sprint
