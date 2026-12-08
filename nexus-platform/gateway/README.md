# Kong API Gateway

## Overview

**Kong Gateway** serves as the north-south API gateway for NexusObserver, providing:
- Multi-tenant authentication via API keys
- Per-tenant and global rate limiting
- Request/response transformation
- Observability (Prometheus metrics, distributed tracing)
- Security (CORS, IP restrictions, bot detection)

**Architecture Position**: External clients → Kong → Internal services (Istio mesh for east-west)

## Features

### ✅ Multi-Tenant Authentication

**API Key Authentication** (`key-auth` plugin):
- API keys passed via `X-API-Key` or `apikey` header
- Per-tenant key validation
- Automatic `X-Tenant-ID` header injection

**Example:**
```bash
curl -H "X-API-Key: acme_api_key_dev_12345" \
  http://localhost:8000/api/v1/query/traces
```

### ✅ Rate Limiting

**Two-Level Rate Limiting**:

1. **Global limits** (per route):
   - Ingestion: 10k requests/min
   - Query: 1k requests/min
   - AI Investigation: 10 requests/min

2. **Per-tenant limits** (consumer-specific):
   - Premium: 5k requests/min
   - Standard: 1k requests/min
   - Basic: 500 requests/min

**Storage**: Redis (fault-tolerant, distributed)

**Headers returned**:
```
X-RateLimit-Limit-Minute: 1000
X-RateLimit-Remaining-Minute: 847
X-RateLimit-Reset: 1634567890
```

### ✅ Request Transformation

**Automatic headers added**:
- `X-Tenant-ID`: Tenant identifier from consumer
- `X-Request-ID`: Unique request identifier (UUID)
- `X-Correlation-ID`: Correlation ID for distributed tracing

**Request size limits**:
- Ingestion (traces): 10MB
- Ingestion (metrics): 5MB
- AI investigation: 1MB

### ✅ Observability

**Prometheus Metrics** (`/metrics` endpoint):
```
kong_http_requests_total{service="telemetry-ingestion",consumer="acme-corp"} 12450
kong_latency_ms{service="query-api",consumer="acme-corp"} 45
kong_bandwidth_bytes{service="telemetry-ingestion",direction="egress"} 1048576
kong_upstream_health_status{upstream="ingestion-gateway"} 1
```

**Distributed Tracing**:
- Propagates `X-Request-ID` and `X-Correlation-ID`
- Integrates with OpenTelemetry collectors

### ✅ CORS Support

Pre-configured for browser clients:
```yaml
origins: ["*"]
methods: [GET, POST, OPTIONS]
headers: [Accept, Authorization, Content-Type, X-API-Key]
credentials: true
max_age: 3600
```

### ✅ Health Checks

Active health checks on upstreams:
- Interval: 5 seconds
- Healthy threshold: 2 successes
- Unhealthy threshold: 3 failures or timeouts

## Configuration

### Declarative Config: `kong.yml`

Kong runs in **DB-less mode** using declarative configuration:
```yaml
_format_version: "3.0"

services:
  - name: telemetry-ingestion
    url: http://ingestion-gateway:8080
    routes:
      - paths: [/api/v1/ingest/traces]
        plugins:
          - name: key-auth
          - name: rate-limiting
```

**Benefits**:
- GitOps-friendly (version controlled)
- Fast startup (no database required)
- Declarative (idempotent)
- Easy rollback

### Environment Variables

```bash
# Kong
KONG_DATABASE=off
KONG_DECLARATIVE_CONFIG=/kong/declarative/kong.yml
KONG_PROXY_ACCESS_LOG=/dev/stdout
KONG_ADMIN_ACCESS_LOG=/dev/stdout
KONG_PROXY_ERROR_LOG=/dev/stderr
KONG_ADMIN_ERROR_LOG=/dev/stderr
KONG_ADMIN_LISTEN=0.0.0.0:8001

# Redis (rate limiting storage)
KONG_REDIS_HOST=redis
KONG_REDIS_PORT=6379
KONG_REDIS_DATABASE=2
```

## Deployment

### Docker Compose

```yaml
services:
  kong:
    image: kong/kong-gateway:3.8
    container_name: nexus-kong
    environment:
      KONG_DATABASE: "off"
      KONG_DECLARATIVE_CONFIG: /kong/declarative/kong.yml
      KONG_PROXY_ACCESS_LOG: /dev/stdout
      KONG_ADMIN_ACCESS_LOG: /dev/stdout
      KONG_PROXY_ERROR_LOG: /dev/stderr
      KONG_ADMIN_ERROR_LOG: /dev/stderr
      KONG_ADMIN_LISTEN: 0.0.0.0:8001
      KONG_PROXY_LISTEN: 0.0.0.0:8000, 0.0.0.0:8443 ssl
    volumes:
      - ./gateway/kong.yml:/kong/declarative/kong.yml:ro
    ports:
      - "8000:8000"  # HTTP proxy
      - "8443:8443"  # HTTPS proxy
      - "8001:8001"  # Admin API
    networks:
      - nexus-net
    depends_on:
      - redis
    healthcheck:
      test: ["CMD", "kong", "health"]
      interval: 10s
      timeout: 5s
      retries: 5
```

### Kubernetes

```yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: kong-declarative-config
data:
  kong.yml: |
    _format_version: "3.0"
    # ... (paste kong.yml content)

---
apiVersion: apps/v1
kind: Deployment
metadata:
  name: kong-gateway
spec:
  replicas: 2
  selector:
    matchLabels:
      app: kong-gateway
  template:
    metadata:
      labels:
        app: kong-gateway
    spec:
      containers:
        - name: kong
          image: kong/kong-gateway:3.8
          env:
            - name: KONG_DATABASE
              value: "off"
            - name: KONG_DECLARATIVE_CONFIG
              value: /kong/declarative/kong.yml
          volumeMounts:
            - name: kong-config
              mountPath: /kong/declarative
              readOnly: true
          ports:
            - containerPort: 8000
              name: proxy
            - containerPort: 8001
              name: admin
      volumes:
        - name: kong-config
          configMap:
            name: kong-declarative-config
```

## API Endpoints

### Proxy Endpoints (Port 8000)

Client requests go through Kong proxy:

```bash
# Ingest traces
curl -X POST http://localhost:8000/api/v1/ingest/traces \
  -H "X-API-Key: acme_api_key_dev_12345" \
  -H "Content-Type: application/json" \
  -d '{"spans": [...]}'

# Query traces
curl -H "X-API-Key: acme_api_key_dev_12345" \
  "http://localhost:8000/api/v1/query/traces?serviceName=checkout&limit=100"

# Get blast radius
curl -H "X-API-Key: acme_api_key_dev_12345" \
  "http://localhost:8000/api/v1/topology/blast-radius/api-gateway?tenant=acme-corp"

# Trigger AI investigation
curl -X POST http://localhost:8000/api/v1/investigate \
  -H "X-API-Key: acme_api_key_dev_12345" \
  -H "Content-Type: application/json" \
  -d '{"incident_id": "inc-123", "primary_service": "checkout"}'
```

### Admin API (Port 8001)

Kong management (read-only in DB-less mode):

```bash
# Get Kong status
curl http://localhost:8001/status

# List services
curl http://localhost:8001/services

# List routes
curl http://localhost:8001/routes

# List consumers
curl http://localhost:8001/consumers

# Get metrics (Prometheus format)
curl http://localhost:8001/metrics
```

## Multi-Tenancy

### Consumer Configuration

Each tenant is a Kong **consumer** with:
- Unique API key
- Custom rate limits
- Automatic `X-Tenant-ID` header injection

**Example consumer:**
```yaml
consumers:
  - username: acme-corp
    custom_id: tenant-acme-corp
    keyauth_credentials:
      - key: acme_api_key_dev_12345
    plugins:
      - name: rate-limiting
        config:
          minute: 5000  # Premium tier
      - name: request-transformer
        config:
          add:
            headers:
              - X-Tenant-ID:acme-corp
```

### Adding New Tenants

1. **Add consumer to `kong.yml`**:
```yaml
consumers:
  - username: new-tenant
    custom_id: tenant-new-tenant
    keyauth_credentials:
      - key: new_tenant_api_key_unique_secret
    plugins:
      - name: rate-limiting
        config:
          minute: 1000  # Standard tier
      - name: request-transformer
        config:
          add:
            headers:
              - X-Tenant-ID:new-tenant
```

2. **Reload Kong config**:
```bash
# Docker
docker exec nexus-kong kong reload

# Kubernetes
kubectl rollout restart deployment/kong-gateway
```

3. **Share API key with tenant** (secure channel).

### Rate Limit Tiers

| Tier | Requests/Min | Use Case |
|------|--------------|----------|
| **Premium** | 5,000 | High-volume enterprise |
| **Standard** | 1,000 | Medium workloads |
| **Basic** | 500 | Small teams, dev/test |
| **AI Investigation** | 10 | Expensive LLM operations |

## Security

### API Key Management

**Best Practices**:
- Generate strong keys: `openssl rand -hex 32`
- Rotate keys quarterly
- Use different keys per environment (dev/staging/prod)
- Store keys in secrets manager (Vault, AWS Secrets Manager)

**Key Format**:
```
{tenant}_{environment}_api_key_{random}
acme_prod_api_key_a1b2c3d4e5f6
```

### IP Restrictions

Enable IP allowlist per environment:
```yaml
plugins:
  - name: ip-restriction
    enabled: true
    config:
      allow:
        - 203.0.113.0/24  # Office network
        - 198.51.100.42   # CI/CD server
```

### Bot Detection

Filter out malicious bots:
```yaml
plugins:
  - name: bot-detection
    enabled: true
    config:
      deny:
        - bot
        - crawler
        - spider
        - scraper
```

### Request Size Limits

Prevent abuse:
- Telemetry ingestion: 10MB max
- Query API: 1MB max
- AI investigation: 1MB max

## Monitoring

### Prometheus Metrics

Kong exposes metrics at `http://localhost:8001/metrics`:

**Key Metrics**:
```prometheus
# Request count per tenant
kong_http_requests_total{service="telemetry-ingestion",consumer="acme-corp"}

# Latency histogram
kong_latency_ms{service="query-api",consumer="acme-corp"}

# Bandwidth usage
kong_bandwidth_bytes{service="telemetry-ingestion",direction="egress",consumer="acme-corp"}

# Upstream health
kong_upstream_health_status{upstream="ingestion-gateway"}

# Rate limit hits
kong_rate_limiting_throttled_total{consumer="acme-corp"}
```

### Grafana Dashboard

Import Kong dashboard:
```bash
# Dashboard ID: 7424 (Kong Official)
# Or custom dashboard with NexusObserver-specific panels
```

**Key Panels**:
- Requests per second (per tenant)
- P50/P95/P99 latency
- Rate limit violations
- Upstream health status
- Bandwidth usage

### Alerts

**Prometheus AlertManager rules**:
```yaml
groups:
  - name: kong_gateway
    rules:
      - alert: KongHighLatency
        expr: histogram_quantile(0.95, kong_latency_ms) > 1000
        for: 5m
        annotations:
          summary: "Kong P95 latency > 1s"

      - alert: KongUpstreamDown
        expr: kong_upstream_health_status == 0
        for: 1m
        annotations:
          summary: "Kong upstream {{ $labels.upstream }} is down"

      - alert: KongRateLimitViolations
        expr: rate(kong_rate_limiting_throttled_total[5m]) > 10
        for: 5m
        annotations:
          summary: "High rate limit violations for {{ $labels.consumer }}"
```

## Troubleshooting

### 401 Unauthorized

**Symptom**: `{"message": "No API key found in request"}`

**Fix**: Add API key header:
```bash
curl -H "X-API-Key: your_api_key_here" ...
```

### 429 Too Many Requests

**Symptom**: `{"message": "API rate limit exceeded"}`

**Fix**: Wait for rate limit window to reset or upgrade tenant tier.

### 503 Service Unavailable

**Symptom**: `{"message": "no Route matched with those values"}`

**Causes**:
- Route path mismatch
- Upstream service down

**Fix**:
```bash
# Check Kong routes
curl http://localhost:8001/routes

# Check upstream health
curl http://localhost:8001/upstreams/ingestion-gateway/health
```

### Config Reload Failed

**Symptom**: `kong reload` returns errors

**Fix**:
```bash
# Validate config syntax
docker exec nexus-kong kong config parse /kong/declarative/kong.yml

# Check logs
docker logs nexus-kong
```

## Performance

### Latency Overhead

Kong adds minimal latency:
- P50: 2-5ms
- P95: 10-15ms
- P99: 20-30ms

**Optimization**:
- Use Redis for rate limiting (fast)
- Enable response caching for read-heavy APIs
- Use connection pooling to upstreams

### Throughput

Single Kong instance:
- 10k requests/sec (simple routes)
- 5k requests/sec (with plugins)
- 2k requests/sec (with rate limiting + transformation)

**Scaling**: Deploy multiple Kong replicas behind load balancer.

## Status

✅ **COMPLETE** - Phase 4 Kong Gateway implementation.

**Key Features**:
- Multi-tenant API key authentication
- Two-level rate limiting (global + per-tenant)
- Redis-backed distributed rate limiting
- Request/response transformation
- Prometheus metrics per tenant
- CORS support
- Health checks and circuit breaking
- Declarative DB-less configuration

**Next Steps**:
- Integrate with Vault for API key storage
- Add OAuth2/JWT support (Phase 6)
- Enable mTLS for upstream connections
- Implement caching for query APIs
