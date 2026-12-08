# API Versioning Strategy for NexusObserver

## Overview

NexusObserver uses **URL-based versioning** for REST APIs with deprecation headers and backward compatibility support.

## Versioning Scheme

### URL Format

```
/api/v{version}/{resource}
```

Examples:
- `/api/v1/events`
- `/api/v2/events`
- `/api/v1/alerts`

### Supported Versions

| Version | Status | Sunset Date | Notes |
|---------|--------|-------------|-------|
| v1 | **Active** | 2027-07-01 | Initial release, deprecated features marked |
| v2 | **Current** | N/A | Latest features, recommended for new integrations |

## Version v1 → v2 Migration

### Breaking Changes in v2

1. **Event Response Structure**
   - **v1**: Flat structure with snake_case
   - **v2**: Nested structure with camelCase, HATEOAS links

2. **Timestamp Format**
   - **v1**: Unix epoch milliseconds (`1721472000000`)
   - **v2**: ISO-8601 with timezone (`2026-07-20T10:00:00Z`)

3. **Pagination**
   - **v1**: Offset-based (`?offset=20&limit=10`)
   - **v2**: Cursor-based (`?cursor=eyJpZCI6MTIzfQ&size=10`)

4. **Error Responses**
   - **v1**: Simple error messages
   - **v2**: RFC 7807 Problem Details

### v1 Event Response (Deprecated)

```json
GET /api/v1/events?tenant_id=tenant-123&limit=10

Response:
{
  "events": [
    {
      "event_id": "evt-123",
      "tenant_id": "tenant-123",
      "event_time": 1721472000000,
      "event_type": "user.login",
      "severity": "INFO",
      "source_system": "auth-service",
      "payload": {"user": "alice"}
    }
  ],
  "total": 150,
  "offset": 0,
  "limit": 10
}
```

### v2 Event Response (Current)

```json
GET /api/v2/events?tenantId=tenant-123&size=10

Response:
{
  "data": [
    {
      "eventId": "evt-123",
      "tenantId": "tenant-123",
      "timestamp": "2026-07-20T10:00:00Z",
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
    "nextCursor": "eyJpZCI6ImV2dC0xMjMiLCJ0aW1lIjoxNzIxNDcyMDAwMDAwfQ==",
    "size": 10,
    "hasMore": true
  },
  "_links": {
    "next": {"href": "/api/v2/events?cursor=eyJpZCI6ImV2dC0xMjMifQ&size=10"}
  }
}
```

## Deprecation Headers

All v1 endpoints return deprecation headers:

```http
HTTP/1.1 200 OK
Deprecation: true
Sunset: Sat, 01 Jul 2027 00:00:00 GMT
Link: </api/v2/events>; rel="successor-version"
Warning: 299 - "API v1 is deprecated. Migrate to v2 by 2027-07-01"
```

### Header Specifications

- **Deprecation**: `true` (RFC 8594)
- **Sunset**: Date when version will be removed (RFC 8594)
- **Link**: URL to successor version with `rel="successor-version"`
- **Warning**: Migration notice with sunset date

## Implementation Guidelines

### Spring Boot Controller Example

```java
@RestController
@RequestMapping("/api/v1")
@Deprecated(since = "2026-01-01", forRemoval = true)
public class EventsV1Controller {

    @GetMapping("/events")
    public ResponseEntity<EventsV1Response> getEvents(
        @RequestParam("tenant_id") String tenantId,
        @RequestParam(defaultValue = "0") int offset,
        @RequestParam(defaultValue = "20") int limit,
        HttpServletRequest request
    ) {
        var response = eventService.getEventsV1(tenantId, offset, limit);
        
        return ResponseEntity.ok()
            .header("Deprecation", "true")
            .header("Sunset", "Sat, 01 Jul 2027 00:00:00 GMT")
            .header("Link", "</api/v2/events>; rel=\"successor-version\"")
            .header("Warning", "299 - \"API v1 is deprecated. Migrate to v2 by 2027-07-01\"")
            .body(response);
    }
}

@RestController
@RequestMapping("/api/v2")
public class EventsV2Controller {

    @GetMapping("/events")
    public ResponseEntity<EventsV2Response> getEvents(
        @RequestParam String tenantId,
        @RequestParam(required = false) String cursor,
        @RequestParam(defaultValue = "20") int size
    ) {
        var response = eventService.getEventsV2(tenantId, cursor, size);
        return ResponseEntity.ok(response);
    }
}
```

### Interceptor for Deprecation Headers

```java
@Component
public class DeprecationInterceptor implements HandlerInterceptor {
    
    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response,
                          Object handler, ModelAndView modelAndView) {
        if (request.getRequestURI().startsWith("/api/v1")) {
            response.addHeader("Deprecation", "true");
            response.addHeader("Sunset", "Sat, 01 Jul 2027 00:00:00 GMT");
            response.addHeader("Link", "<" + request.getRequestURI().replace("/v1/", "/v2/") + 
                               ">; rel=\"successor-version\"");
            response.addHeader("Warning", "299 - \"API v1 is deprecated. Migrate to v2 by 2027-07-01\"");
        }
    }
}
```

## Client Migration Guide

### Step 1: Update Base URL

```java
// Old
String baseUrl = "https://api.nexusobserver.com/api/v1";

// New
String baseUrl = "https://api.nexusobserver.com/api/v2";
```

### Step 2: Update Request Parameters

```java
// Old (v1)
GET /api/v1/events?tenant_id=tenant-123&offset=20&limit=10

// New (v2)
GET /api/v2/events?tenantId=tenant-123&size=10&cursor=eyJpZCI6MTIzfQ
```

### Step 3: Update Response Parsing

```java
// Old (v1)
JsonObject response = parseResponse();
long timestamp = response.get("event_time").getAsLong();
String eventId = response.get("event_id").getAsString();

// New (v2)
JsonObject response = parseResponse();
String timestamp = response.get("timestamp").getAsString();
Instant instant = Instant.parse(timestamp);
String eventId = response.get("eventId").getAsString();
```

### Step 4: Implement Cursor-Based Pagination

```java
// Old (v1)
int offset = 0;
int limit = 20;
while (true) {
    Response resp = client.get("/api/v1/events?offset=" + offset + "&limit=" + limit);
    if (resp.events.isEmpty()) break;
    offset += limit;
}

// New (v2)
String cursor = null;
while (true) {
    String url = cursor == null ? "/api/v2/events?size=20" : "/api/v2/events?cursor=" + cursor + "&size=20";
    Response resp = client.get(url);
    if (!resp.pagination.hasMore) break;
    cursor = resp.pagination.nextCursor;
}
```

## Monitoring Deprecation Usage

### Prometheus Metrics

```prometheus
# v1 API usage (should decrease over time)
api_requests_total{version="v1",endpoint="/events"} 1234

# v2 API usage (should increase)
api_requests_total{version="v2",endpoint="/events"} 5678

# Deprecation header detection
deprecated_api_usage_total{version="v1",client_id="client-123"} 100
```

### Alert Rules

```yaml
groups:
  - name: api_deprecation
    rules:
      - alert: HighV1ApiUsage
        expr: rate(api_requests_total{version="v1"}[5m]) > 10
        for: 1h
        annotations:
          summary: "High v1 API usage from {{ $labels.client_id }}"
          description: "Client should migrate to v2 before sunset date"
      
      - alert: SunsetApproaching
        expr: (timestamp(api_requests_total{version="v1"}) + 7776000) < time()
        # 90 days before sunset
        annotations:
          summary: "API v1 sunset approaching"
          description: "90 days until v1 API removal"
```

## Testing Both Versions

### Contract Tests

```java
@Test
public void testV1AndV2Compatibility() {
    // v1 request
    Response v1Response = client.get("/api/v1/events?tenant_id=tenant-123&limit=10");
    
    // v2 request
    Response v2Response = client.get("/api/v2/events?tenantId=tenant-123&size=10");
    
    // Verify same data, different format
    assertThat(v1Response.events.size()).isEqualTo(v2Response.data.size());
    assertThat(convertV1ToV2(v1Response.events.get(0)))
        .isEqualTo(v2Response.data.get(0));
}
```

## Version Sunset Process

1. **T-90 days**: Email notifications to API consumers
2. **T-60 days**: Log warnings for v1 usage
3. **T-30 days**: Rate limit v1 endpoints (soft limit)
4. **T-14 days**: Final migration notice
5. **T-0 days**: Remove v1 endpoints, return `410 Gone`

### 410 Gone Response

```json
GET /api/v1/events

HTTP/1.1 410 Gone
Content-Type: application/problem+json

{
  "type": "https://api.nexusobserver.com/errors/api-version-sunset",
  "title": "API Version No Longer Available",
  "status": 410,
  "detail": "API v1 was sunset on 2027-07-01. Please use v2.",
  "instance": "/api/v1/events",
  "successorVersion": "/api/v2/events"
}
```

## References

- [RFC 8594 - Sunset Header Field](https://www.rfc-editor.org/rfc/rfc8594.html)
- [RFC 7807 - Problem Details](https://www.rfc-editor.org/rfc/rfc7807.html)
- [REST API Versioning Best Practices](https://restfulapi.net/versioning/)
