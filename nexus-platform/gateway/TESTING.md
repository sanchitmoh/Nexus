# Kong Gateway Testing Guide

## Quick Start

### 1. Start Kong

```bash
cd nexus-platform
docker-compose up -d kong
```

### 2. Verify Kong is Running

```bash
# Check health
curl http://localhost:8001/status

# Expected output:
# {"database":{"reachable":false},"memory":{"lua_shared_dicts":{...}},"server":{"connections_accepted":1,...}}
```

### 3. Test API Key Authentication

**Without API key (should fail with 401)**:
```bash
curl -v http://localhost:8000/api/v1/topology/blast-radius/api-gateway?tenant=acme-corp

# Expected: HTTP/1.1 401 Unauthorized
# {"message":"No API key found in request"}
```

**With valid API key (should succeed)**:
```bash
curl -H "X-API-Key: acme_api_key_dev_12345" \
  "http://localhost:8000/api/v1/topology/blast-radius/api-gateway?tenant=acme-corp"

# Expected: HTTP/1.1 200 OK
# (Response from graph-service)
```

### 4. Test Rate Limiting

**Send requests until rate limit hit**:
```bash
# Send 100 requests rapidly
for i in {1..100}; do
  curl -H "X-API-Key: initech_api_key_dev_11111" \
    "http://localhost:8000/api/v1/topology?tenant=initech-inc"
  echo "Request $i"
done

# After ~50 requests (initech has 500/min limit), expect:
# HTTP/1.1 429 Too Many Requests
# {"message":"API rate limit exceeded"}
```

**Check rate limit headers**:
```bash
curl -v -H "X-API-Key: acme_api_key_dev_12345" \
  "http://localhost:8000/api/v1/topology?tenant=acme-corp" 2>&1 | grep -i rate

# Expected headers:
# X-RateLimit-Limit-Minute: 5000
# X-RateLimit-Remaining-Minute: 4999
# RateLimit-Reset: 1234567890
```

### 5. Test Multi-Tenancy

**Verify tenant header injection**:
```bash
# Start a mock upstream that echoes headers
docker run -d --name echo-server --network nexus-net \
  mendhak/http-https-echo:latest

# Update kong.yml to route to echo-server, then:
curl -H "X-API-Key: acme_api_key_dev_12345" \
  http://localhost:8000/api/v1/test

# Check response for X-Tenant-ID header
# Should see: "X-Tenant-ID": "acme-corp"
```

## Test Scenarios

### Scenario 1: Telemetry Ingestion

```bash
# Ingest traces via Kong
curl -X POST http://localhost:8000/api/v1/ingest/traces \
  -H "X-API-Key: acme_api_key_dev_12345" \
  -H "Content-Type: application/json" \
  -d '{
    "resourceSpans": [{
      "resource": {
        "attributes": [{"key": "service.name", "value": {"stringValue": "test-service"}}]
      },
      "scopeSpans": [{
        "spans": [{
          "traceId": "1234567890abcdef",
          "spanId": "abcdef123456",
          "name": "test-span",
          "kind": 1,
          "startTimeUnixNano": "1234567890000000000",
          "endTimeUnixNano": "1234567890100000000"
        }]
      }]
    }]
  }'

# Expected: HTTP/1.1 200 OK
# Trace forwarded to ingestion-gateway
```

### Scenario 2: Query API

```bash
# Query traces via Kong
curl -H "X-API-Key: globex_api_key_dev_67890" \
  "http://localhost:8000/api/v1/query/traces?serviceName=test-service&limit=10"

# Expected: HTTP/1.1 200 OK
# (Response from query-api)
```

### Scenario 3: AI Investigation

```bash
# Trigger AI investigation (rate limited to 10/min)
curl -X POST http://localhost:8000/api/v1/investigate \
  -H "X-API-Key: acme_api_key_dev_12345" \
  -H "Content-Type: application/json" \
  -d '{
    "incident_id": "inc-test-123",
    "tenant_id": "acme-corp",
    "primary_service": "checkout-service",
    "reason": "High error rate",
    "max_score": 8.5
  }'

# Expected: HTTP/1.1 200 OK
# Investigation started (check Temporal UI)
```

### Scenario 4: CORS Preflight

```bash
# OPTIONS request for CORS
curl -X OPTIONS http://localhost:8000/api/v1/query/traces \
  -H "Origin: https://dashboard.example.com" \
  -H "Access-Control-Request-Method: GET" \
  -H "Access-Control-Request-Headers: X-API-Key"

# Expected headers:
# Access-Control-Allow-Origin: https://dashboard.example.com
# Access-Control-Allow-Methods: GET, POST, OPTIONS
# Access-Control-Allow-Headers: Accept, Authorization, Content-Type, X-API-Key
```

## Monitoring Tests

### Prometheus Metrics

```bash
# Get Kong metrics
curl http://localhost:8001/metrics | grep kong_

# Key metrics to verify:
# kong_http_requests_total
# kong_latency_ms
# kong_bandwidth_bytes
# kong_upstream_health_status
```

### Request Tracing

```bash
# Send request with correlation ID
curl -H "X-API-Key: acme_api_key_dev_12345" \
  -H "X-Correlation-ID: test-trace-12345" \
  "http://localhost:8000/api/v1/topology?tenant=acme-corp"

# Verify correlation ID propagated in response
# Check ingestion-gateway logs for correlation ID
docker logs nexus-ingestion-gateway | grep test-trace-12345
```

## Load Testing

### Apache Bench

```bash
# 10,000 requests, 100 concurrent
ab -n 10000 -c 100 \
  -H "X-API-Key: acme_api_key_dev_12345" \
  "http://localhost:8000/api/v1/topology?tenant=acme-corp"

# Expected:
# - Most requests succeed (HTTP 200)
# - Some requests hit rate limit (HTTP 429)
# - Average latency <50ms
```

### K6 Load Test

```javascript
// k6/kong-load-test.js
import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 50,
  duration: '30s',
  thresholds: {
    http_req_duration: ['p(95)<100'],
    http_req_failed: ['rate<0.01'],
  },
};

export default function () {
  const res = http.get('http://localhost:8000/api/v1/topology?tenant=acme-corp', {
    headers: { 'X-API-Key': 'acme_api_key_dev_12345' },
  });

  check(res, {
    'status is 200': (r) => r.status === 200,
    'latency < 50ms': (r) => r.timings.duration < 50,
  });
}
```

```bash
# Run K6 test
k6 run k6/kong-load-test.js
```

## Troubleshooting Tests

### Test 1: Config Validation

```bash
# Validate kong.yml syntax
docker exec nexus-kong kong config parse /kong/declarative/kong.yml

# Expected: "parse successful"
```

### Test 2: Service Discovery

```bash
# List Kong services
curl http://localhost:8001/services | jq '.data[] | {name, host, port}'

# Expected: All services listed (telemetry-ingestion, query-api, etc.)
```

### Test 3: Route Matching

```bash
# List routes with path matching
curl http://localhost:8001/routes | jq '.data[] | {name, paths, service}'

# Verify paths match expected routes
```

### Test 4: Consumer Validation

```bash
# List consumers
curl http://localhost:8001/consumers | jq '.data[] | {username, custom_id}'

# Expected: acme-corp, globex-ltd, initech-inc
```

### Test 5: Plugin Status

```bash
# List enabled plugins
curl http://localhost:8001/plugins | jq '.data[] | {name, consumer, route}'

# Verify key-auth, rate-limiting, cors, prometheus enabled
```

## Integration Tests

### Test Suite

```bash
#!/bin/bash
# gateway/test-integration.sh

set -e

echo "=== Kong Integration Tests ==="

# Test 1: Health check
echo "Test 1: Health check"
curl -f http://localhost:8001/status > /dev/null
echo "✓ Kong is healthy"

# Test 2: Authentication required
echo "Test 2: Authentication required"
STATUS=$(curl -s -o /dev/null -w "%{http_code}" http://localhost:8000/api/v1/topology?tenant=test)
[ "$STATUS" = "401" ] && echo "✓ Unauthenticated requests blocked" || exit 1

# Test 3: Valid API key accepted
echo "Test 3: Valid API key accepted"
STATUS=$(curl -s -o /dev/null -w "%{http_code}" \
  -H "X-API-Key: acme_api_key_dev_12345" \
  http://localhost:8000/api/v1/topology?tenant=acme-corp)
[ "$STATUS" = "200" ] && echo "✓ Authenticated requests allowed" || exit 1

# Test 4: Rate limiting works
echo "Test 4: Rate limiting"
for i in {1..600}; do
  curl -s -o /dev/null -H "X-API-Key: initech_api_key_dev_11111" \
    http://localhost:8000/api/v1/topology?tenant=initech-inc
done
STATUS=$(curl -s -o /dev/null -w "%{http_code}" \
  -H "X-API-Key: initech_api_key_dev_11111" \
  http://localhost:8000/api/v1/topology?tenant=initech-inc)
[ "$STATUS" = "429" ] && echo "✓ Rate limiting triggered" || exit 1

# Test 5: Metrics exposed
echo "Test 5: Metrics"
curl -f http://localhost:8001/metrics | grep -q kong_http_requests_total
echo "✓ Prometheus metrics available"

echo "=== All tests passed ==="
```

Run tests:
```bash
chmod +x gateway/test-integration.sh
./gateway/test-integration.sh
```

## Expected Results

### Successful Setup

✅ Kong health check returns 200  
✅ Unauthenticated requests return 401  
✅ Valid API keys return 200  
✅ Rate limits trigger 429 after threshold  
✅ X-Tenant-ID header injected  
✅ Prometheus metrics exposed  
✅ CORS headers present  
✅ Request/Correlation IDs propagated

### Common Issues

**Issue**: Kong returns 503 "Service Unavailable"  
**Cause**: Upstream service not running  
**Fix**: `docker-compose up -d ingestion-gateway query-api graph-service`

**Issue**: Kong returns 500 "Internal Server Error"  
**Cause**: Invalid kong.yml configuration  
**Fix**: `docker exec nexus-kong kong config parse /kong/declarative/kong.yml`

**Issue**: Rate limiting not working  
**Cause**: Redis connection failed  
**Fix**: `docker-compose up -d redis` and check Redis health

## Status

✅ **Complete** - Kong Gateway testing guide with integration tests, load tests, and troubleshooting.

Run full test suite:
```bash
./gateway/test-integration.sh && k6 run k6/kong-load-test.js
```
