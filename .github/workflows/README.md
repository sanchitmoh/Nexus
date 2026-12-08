# CI/CD Pipeline Documentation

## Overview

This directory contains GitHub Actions workflows for automated testing, containerization, security scanning, and deployment of the NexusObserver platform.

## Step-by-Step Progressive Workflows

The workflows are organized from a minimal starter pipeline to a full production-ready CI/CD pipeline:

| Stage | Workflow File | Purpose | Triggers |
|---|---|---|---|
| **1. Basic CI** | [`01-basic-ci.yml`](./01-basic-ci.yml) | Minimal starter CI: Java build + unit tests, Python AI compile check, local Docker smoke build | `push`, `pull_request`, `workflow_dispatch` |
| **2. Test Cases** | [`02-test-cases.yml`](./02-test-cases.yml) | Full test pyramid: Flyway validation, Surefire unit tests, Failsafe Testcontainers ITs, Pact contracts, Python AI lint/pytest, k6 E2E | `push`, `pull_request`, `workflow_dispatch`, `workflow_call` |
| **3. Containerize** | [`03-containerize.yml`](./03-containerize.yml) | Multi-service Docker builds (`spring-service.Dockerfile` + AI/OTel images), Trivy image scan (SARIF), GHCR push, SLSA provenance attestation | `push` (`main`, `v*.*.*`), `pull_request`, `workflow_dispatch`, `workflow_call` |
| **4. Production CI/CD** | [`04-production-cicd.yml`](./04-production-cicd.yml) | End-to-end delivery: Gitleaks + Trivy FS/IaC + Helm lint → Test Suite → Schema Registry check → Containerize & Attest → Staging auto-deploy → Production approval-gated release | `push` (`main`, `v*.*.*`), `pull_request`, `workflow_dispatch` |
| *Legacy CI* | [`ci.yml`](./ci.yml) | Original single-file CI workflow (Flyway, Maven tests, Schema Check, Code Quality, k6) | `push`, `pull_request` |

### Required GitHub Environments & Secrets (Stage 4)

Both `staging` and `production` environments are defined, with **staging active by default**:

1. **Bootstrap both GitHub Environments** (once pushed to GitHub):
   ```bash
   ./scripts/setup-github-environments.sh <owner/repo> [reviewer-username]
   # or on Windows:
   .\scripts\setup-github-environments.ps1 -Repo "<owner/repo>"
   ```
   - `staging`: active default environment; auto-deploys on `main`/`develop` pushes using [`values-staging.yaml`](../../nexus-platform/helm/charts/nexus-platform/values-staging.yaml).
   - `production`: pre-configured with [`values-production.yaml`](../../nexus-platform/helm/charts/nexus-platform/values-production.yaml) and gated behind repository variable `ENABLE_PRODUCTION_DEPLOY == 'true'` (or explicit `workflow_dispatch` selection).
2. **Environment Secrets**:
   - `KUBECONFIG_STAGING` (base64-encoded kubeconfig in `staging` environment)
   - `KUBECONFIG_PRODUCTION` (base64-encoded kubeconfig in `production` environment)
   - `SLACK_WEBHOOK_URL` *(optional)*: Slack incoming webhook for deployment notifications
3. **Container Registry**: Uses `GITHUB_TOKEN` with `packages: write` to publish images to `ghcr.io`.

### Containerization Support

- [`nexus-platform/docker/spring-service.Dockerfile`](../../nexus-platform/docker/spring-service.Dockerfile): Multi-stage layered Spring Boot 3.4 / Java 21 Dockerfile (`SERVICE_NAME` and `HTTP_PORT` build args, non-root `1000:1000` user matching Helm `securityContext`)
- [`nexus-platform/.dockerignore`](../../nexus-platform/.dockerignore): Excludes build outputs (`target/`, `__pycache__/`, logs) from build contexts

## Workflows

### Legacy CI Pipeline (`ci.yml`)

The main continuous integration pipeline that runs on every push and pull request to `main` and `develop` branches.

#### Jobs

##### 1. **flyway-validate** 🔍
**Purpose:** Validates database schema integrity and migration consistency.

**What it does:**
- Spins up a PostgreSQL 16 container
- Runs `flyway:validate` against a clean database to ensure migrations are consistent
- Runs `flyway:info` to display migration status
- Applies all migrations using `flyway:migrate`
- Validates again after migration to ensure schema matches expectations

**Why it matters:**
- Catches migration conflicts early
- Prevents schema drift between environments
- Ensures all migrations are reversible and idempotent
- Enforces the **"no schema change outside Flyway"** rule from the implementation plan

**Enforcement:**
- ✅ **CI fails if** any migration file has been modified after being applied
- ✅ **CI fails if** checksums don't match between environments
- ✅ **CI fails if** migrations are out of order
- ✅ **CI fails if** SQL syntax errors exist in migration files

**Database Configuration:**
```yaml
POSTGRES_DB: nexus
POSTGRES_USER: nexus
POSTGRES_PASSWORD: nexus_test
```

##### 2. **build-and-test** 🔨
**Purpose:** Compiles the entire monorepo, runs unit tests, and executes integration tests.

**Dependencies:** Requires `flyway-validate` to pass first.

**What it does:**
- Builds all Maven modules with `mvn clean install`
- Runs all unit test suites (`*Test.java`)
- Runs all integration test suites (`*IT.java`) with Testcontainers
- Generates comprehensive test reports (JUnit XML)
- Uploads test results as artifacts

**Test Execution:**
```bash
# Unit tests (Surefire)
mvn test

# Integration tests (Failsafe)
mvn verify -DskipUTs=true
```

**Artifacts:**
- JUnit test reports (`.xml` format)
- Surefire reports (unit tests)
- Failsafe reports (integration tests)
- Build logs

**Integration Test Coverage:**
- ✅ IngestionGatewayApplicationIT - REST API, Flyway, Kafka routing, rate limiting
- ✅ AlertEngineApplicationIT - CQRS, snapshot store, tenant isolation
- ✅ PostgresAlertStoreIT - Event/snapshot/incident stores with real Postgres
- ✅ ClickHouseWriterIT - Kafka → ClickHouse pipeline (1000 spans)
- ✅ AuditLedgerIT - Hash-chain integrity, concurrent appends, tamper detection
- ✅ QueryIncidentsIT - Tenant-scoped queries
- ✅ TopologyGraphIT - Blast radius, Neo4j operations
- ✅ StreamProcessorIT - Kafka consumption, watermarking
- ✅ NotificationServiceIT - Incident routing, PagerDuty/Slack

**Infrastructure via Testcontainers:**
- PostgreSQL 16
- Kafka (Confluent 7.7)
- ClickHouse 24.12
- Redis 7
- Neo4j 5

##### 3. **schema-compatibility-check** 📋
**Purpose:** Validates Protobuf schema compatibility with the Schema Registry.

**Dependencies:** Requires `flyway-validate` to pass first.

**What it does:**
- Spins up Kafka + Zookeeper + Confluent Schema Registry
- Runs the custom `schema-check` tool to validate backward compatibility
- Ensures no breaking changes in Protobuf schemas

**Why it matters:**
- Prevents breaking changes in Kafka message schemas
- Enforces `BACKWARD_TRANSITIVE` compatibility mode
- Catches schema evolution issues before production

##### 4. **code-quality** ✨
**Purpose:** Runs static analysis and code style checks.

**What it does:**
- Runs `mvn verify` for additional quality checks
- Optionally runs `checkstyle` (currently non-blocking)

---

## Test Execution Flow

```
CI Pipeline Trigger (push/PR)
│
├─► flyway-validate
│   ├─► Start PostgreSQL container
│   ├─► Run flyway:validate (pre-migration)
│   ├─► Run flyway:info
│   ├─► Run flyway:migrate
│   └─► Run flyway:validate (post-migration)
│
├─► build-and-test (depends on flyway-validate)
│   ├─► mvn clean install -DskipTests
│   ├─► mvn test (unit tests - Surefire)
│   ├─► mvn verify -DskipUTs=true (integration tests - Failsafe)
│   │   ├─► Start Testcontainers (Postgres, Kafka, ClickHouse, Redis, Neo4j)
│   │   ├─► Run 9 integration test suites
│   │   └─► Stop containers
│   ├─► Generate test reports
│   └─► Upload artifacts
│
├─► schema-compatibility-check (depends on flyway-validate)
│   ├─► Start Kafka + Schema Registry containers
│   ├─► Run schema compatibility validation
│   └─► Stop containers
│
└─► code-quality (parallel)
    ├─► mvn verify
    └─► checkstyle:check
```

---

## Running Flyway Locally

### Prerequisites
```bash
# Ensure PostgreSQL is running
docker run -d --name nexus-postgres \
  -e POSTGRES_DB=nexus \
  -e POSTGRES_USER=nexus \
  -e POSTGRES_PASSWORD=nexus_dev \
  -p 5432:5432 \
  postgres:16-alpine
```

### Validate Migrations
```bash
cd nexus-platform/services/ingestion-gateway

# Check migration status
mvn flyway:info \
  -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
  -Dflyway.user=nexus \
  -Dflyway.password=nexus_dev

# Validate schema integrity (does NOT apply migrations)
mvn flyway:validate \
  -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
  -Dflyway.user=nexus \
  -Dflyway.password=nexus_dev

# Apply pending migrations
mvn flyway:migrate \
  -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
  -Dflyway.user=nexus \
  -Dflyway.password=nexus_dev
```

### Clean Database (⚠️ DESTRUCTIVE - Local Only)
```bash
# WARNING: This drops all objects in the schema
mvn flyway:clean \
  -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
  -Dflyway.user=nexus \
  -Dflyway.password=nexus_dev

# Clean is DISABLED in CI (cleanDisabled: true)
```

### Repair Migration History
If checksums fail due to formatting changes (spaces, comments):
```bash
mvn flyway:repair \
  -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
  -Dflyway.user=nexus \
  -Dflyway.password=nexus_dev
```

---

## Flyway Migration Rules

### ✅ DO

1. **Use sequential versioning:** `V1__`, `V2__`, `V3__` (no gaps)
2. **Never modify applied migrations:** Once merged to `main`, migrations are immutable
3. **Use descriptive names:** `V10__add_alert_severity_index.sql`
4. **Test locally first:**
   ```bash
   mvn flyway:validate && mvn flyway:migrate
   ```
5. **Make migrations idempotent:** Use `IF NOT EXISTS`, `IF EXISTS`
6. **Add rollback instructions** in comments if not reversible

### ❌ DON'T

1. **Never edit a migration file** after it's been applied in any environment
2. **Don't use `flyway:clean`** outside local development
3. **Don't skip version numbers** (e.g., V5 → V7)
4. **Don't commit broken SQL** - always validate syntax locally
5. **Don't create schema changes** outside Flyway migrations

### Migration Template

```sql
-- V11__add_alert_routing_table.sql
-- Purpose: Add routing configuration for alert notifications
-- Author: your-name
-- Date: 2026-07-16
-- Rollback: DROP TABLE IF EXISTS alert_routing;

CREATE TABLE IF NOT EXISTS alert_routing (
    id BIGSERIAL PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    destination_type VARCHAR(50) NOT NULL,
    destination_config JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_alert_routing_tenant 
    ON alert_routing(tenant_id);

COMMENT ON TABLE alert_routing IS 
    'Tenant-specific routing rules for alert notifications';
```

---

## Troubleshooting

### Problem: `flyway:validate` fails with checksum mismatch

**Cause:** Migration file was modified after being applied.

**Solution:**
```bash
# 1. Check which migration failed
mvn flyway:info

# 2. Either:
#    a) Revert your changes to the migration file, OR
#    b) Create a new migration with the fix

# 3. If the change was cosmetic (whitespace, comments), repair:
mvn flyway:repair
```

### Problem: `Validate failed: Detected applied migration not resolved locally`

**Cause:** Local workspace is missing a migration that exists in the database.

**Solution:**
```bash
git pull origin main
```

### Problem: `Migration checksum mismatch`

**Cause:** Different line endings (CRLF vs LF) or encoding issues.

**Solution:**
```bash
# Ensure Git uses LF line endings
git config core.autocrlf input

# Re-checkout the migration files
git checkout -- nexus-platform/services/ingestion-gateway/src/main/resources/db/migration/*.sql
```

---

## CI Environment Variables

The CI pipeline uses these environment variables:

| Variable | Default | Purpose |
|----------|---------|---------|
| `JAVA_VERSION` | `21` | JDK version for builds |
| `MAVEN_OPTS` | `-Xmx2g` | Maven JVM settings |
| `POSTGRES_JDBC_URL` | `jdbc:postgresql://localhost:5432/nexus` | Database connection |
| `POSTGRES_USER` | `nexus` | Database username |
| `POSTGRES_PASSWORD` | `nexus_test` | Database password (CI) |

---

## Adding New Migrations

### Step 1: Create Migration File
```bash
cd nexus-platform/services/ingestion-gateway/src/main/resources/db/migration

# Find next version number
ls -1 V*.sql | tail -1
# Output: V9__add_incident_detail.sql

# Create V10
cat > V10__your_migration_name.sql << 'EOF'
-- V10__your_migration_name.sql
-- Purpose: Brief description
-- Author: your-name

-- Your SQL here
EOF
```

### Step 2: Validate Locally
```bash
cd nexus-platform/services/ingestion-gateway

# Check syntax
psql -h localhost -U nexus -d nexus -f src/main/resources/db/migration/V10__your_migration_name.sql

# Run Flyway validation
mvn flyway:validate -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                     -Dflyway.user=nexus \
                     -Dflyway.password=nexus_dev
```

### Step 3: Commit and Push
```bash
git add nexus-platform/services/ingestion-gateway/src/main/resources/db/migration/V10__*.sql
git commit -m "feat(db): add migration for X"
git push
```

The CI pipeline will automatically validate your migration.

---

## References

- [Flyway Documentation](https://flywaydb.org/documentation/)
- [Flyway Maven Plugin](https://flywaydb.org/documentation/usage/maven)
- [Flyway Best Practices](https://flywaydb.org/documentation/concepts/migrations#best-practices)
- [NexusObserver Implementation Plan](../../doc/implementation_plan.md)
- [Gap Analysis Report](../../GAP_ANALYSIS_REPORT.md)
