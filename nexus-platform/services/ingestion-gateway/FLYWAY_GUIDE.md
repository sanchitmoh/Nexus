# Flyway Database Migration Guide

## Overview

The `ingestion-gateway` service is the **sole owner** of all PostgreSQL schema migrations in NexusObserver. All other services (`alert-engine`, `audit-service`, `query-api`, etc.) are schema consumers only and have `flyway.enabled: false`.

## Quick Commands

### Local Development

```bash
# Terminal setup
cd nexus-platform/services/ingestion-gateway

# View migration status
mvn flyway:info -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                 -Dflyway.user=nexus \
                 -Dflyway.password=nexus_dev

# Validate migrations (without applying)
mvn flyway:validate -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                     -Dflyway.user=nexus \
                     -Dflyway.password=nexus_dev

# Apply pending migrations
mvn flyway:migrate -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                    -Dflyway.user=nexus \
                    -Dflyway.password=nexus_dev

# Repair checksum mismatches (cosmetic changes only)
mvn flyway:repair -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                   -Dflyway.user=nexus \
                   -Dflyway.password=nexus_dev
```

### Using Docker Compose

```bash
# Start PostgreSQL
cd nexus-platform
docker-compose up -d postgres

# Migrations run automatically when ingestion-gateway starts
docker-compose up ingestion-gateway
```

---

## Current Migrations

| Version | File | Purpose |
|---------|------|---------|
| V1 | `V1__init_tenants.sql` | Multi-tenant foundation |
| V2 | `V2__init_services.sql` | Service registry |
| V3 | `V3__init_incidents.sql` | Incident tracking |
| V4 | `V4__init_users.sql` | User management |
| V5 | `V5__init_alert_rules.sql` | Alert rule definitions |
| V6 | `V6__init_audit_ledger.sql` | Hash-chained audit log |
| V7 | `V7__init_alert_events.sql` | Alert event stream |
| V8 | `V8__init_alert_snapshots.sql` | Alert state snapshots |
| V9 | `V9__add_incident_detail.sql` | JSONB detail column |

All migrations are located in:
```
src/main/resources/db/migration/
```

---

## Creating a New Migration

### Step 1: Determine Next Version Number

```bash
cd nexus-platform/services/ingestion-gateway/src/main/resources/db/migration
ls -1 V*.sql | tail -1
# Output: V9__add_incident_detail.sql
# Next version: V10
```

### Step 2: Create Migration File

**Naming Convention:** `V{version}__{description_in_snake_case}.sql`

```bash
# Example: V10__add_alert_severity_index.sql
cat > V10__add_alert_severity_index.sql << 'EOF'
-- V10__add_alert_severity_index.sql
-- Purpose: Improve query performance for severity-based alert filtering
-- Author: jane-doe
-- Date: 2026-07-16
-- Rollback: DROP INDEX IF EXISTS idx_alert_events_severity;

-- Add index on severity column for faster filtering
CREATE INDEX IF NOT EXISTS idx_alert_events_severity 
    ON alert_events(severity) 
    WHERE severity IN ('critical', 'high');

-- Update table comment
COMMENT ON TABLE alert_events IS 
    'Real-time alert events with severity-optimized indexing (V10)';
EOF
```

### Step 3: Make Migration Idempotent

Use these patterns:

```sql
-- Tables
CREATE TABLE IF NOT EXISTS table_name (...);

-- Columns (PostgreSQL 9.6+)
ALTER TABLE table_name 
    ADD COLUMN IF NOT EXISTS column_name VARCHAR(100);

-- Indexes
CREATE INDEX IF NOT EXISTS idx_name ON table_name(column);

-- Constraints (check existence first)
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint 
        WHERE conname = 'fk_name'
    ) THEN
        ALTER TABLE table_name 
            ADD CONSTRAINT fk_name 
            FOREIGN KEY (col) REFERENCES other_table(id);
    END IF;
END $$;
```

### Step 4: Test Locally

```bash
# Test SQL syntax directly
psql -h localhost -U nexus -d nexus \
     -f src/main/resources/db/migration/V10__add_alert_severity_index.sql

# If successful, clean and re-run via Flyway
cd ../../../../../  # Back to ingestion-gateway root

# Clean database (local only!)
mvn flyway:clean -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                  -Dflyway.user=nexus \
                  -Dflyway.password=nexus_dev

# Migrate from scratch
mvn flyway:migrate -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                    -Dflyway.user=nexus \
                    -Dflyway.password=nexus_dev

# Validate
mvn flyway:validate -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                     -Dflyway.user=nexus \
                     -Dflyway.password=nexus_dev
```

### Step 5: Commit and Push

```bash
git add src/main/resources/db/migration/V10__*.sql
git commit -m "feat(db): add severity index to alert_events table"
git push origin feature/add-severity-index
```

### Step 6: CI Validation

The GitHub Actions workflow (`.github/workflows/ci.yml`) will automatically:
1. ✅ Validate migration syntax
2. ✅ Check migration ordering
3. ✅ Verify checksums
4. ✅ Apply migrations to test database
5. ✅ Re-validate after application

---

## Migration Best Practices

### ✅ DO

1. **Always use `IF NOT EXISTS`** for CREATE statements
2. **Include rollback instructions** in comments
3. **Add table/column comments** for documentation
4. **Test on local PostgreSQL first** before committing
5. **Use meaningful version descriptions** (snake_case)
6. **Keep migrations small and focused** (one logical change)
7. **Add indexes for new foreign keys** immediately
8. **Document author and date** in migration header

### ❌ DON'T

1. **Never edit a migration** after it's been applied
2. **Don't use `DROP TABLE`** without team approval
3. **Don't skip version numbers** (must be sequential)
4. **Don't commit untested SQL** (run locally first)
5. **Don't create destructive migrations** without rollback plan
6. **Don't use `TRUNCATE`** in migrations
7. **Don't modify data** without backups
8. **Don't use `flyway:clean`** on shared databases

---

## Troubleshooting

### Problem: Migration fails with syntax error

```
ERROR: syntax error at or near "CREAT"
```

**Solution:**
1. Fix the SQL in the migration file
2. If migration hasn't been committed to `main`:
   - Edit the file directly
3. If migration is already in `main`:
   - Create a new migration with the fix
   - Never edit applied migrations

---

### Problem: Checksum mismatch

```
Migration checksum mismatch for migration version 7
```

**Cause:** The migration file content changed after being applied.

**Solution A** (cosmetic changes only - whitespace, comments):
```bash
mvn flyway:repair -Dflyway.url=jdbc:postgresql://localhost:5432/nexus \
                   -Dflyway.user=nexus \
                   -Dflyway.password=nexus_dev
```

**Solution B** (actual SQL change):
```bash
# Revert the file to original state
git checkout origin/main -- src/main/resources/db/migration/V7__*.sql

# Create a new migration with your change
# e.g., V10__fix_alert_events_index.sql
```

---

### Problem: Migration applied out of order

```
Detected applied migration not resolved locally: 10
```

**Solution:**
```bash
# Pull latest migrations
git pull origin main

# Validate
mvn flyway:validate
```

---

### Problem: Local database out of sync

```
ERROR: relation "alert_events" already exists
```

**Solution:**
```bash
# Option 1: Clean and rebuild (local only!)
mvn flyway:clean && mvn flyway:migrate

# Option 2: Drop database manually
psql -h localhost -U nexus -d postgres -c "DROP DATABASE nexus;"
psql -h localhost -U nexus -d postgres -c "CREATE DATABASE nexus;"
mvn flyway:migrate
```

---

## Rollback Strategies

Flyway does not support automatic rollbacks. For production:

### Strategy 1: Forward-Fix Migration
Create a new migration that undoes the previous one:

```sql
-- V11__rollback_severity_index.sql
DROP INDEX IF EXISTS idx_alert_events_severity;
```

### Strategy 2: Manual Rollback
1. Document rollback SQL in the original migration comments
2. Apply manually via `psql` if needed
3. Update `flyway_schema_history` table:

```sql
-- Remove migration entry
DELETE FROM flyway_schema_history WHERE version = '10';
```

---

## CI Pipeline Integration

The CI pipeline runs these checks on every PR:

### 1. Flyway Validate Job
- Spins up PostgreSQL 16 in GitHub Actions
- Runs `flyway:validate` to check migration integrity
- Applies all migrations to verify they work
- Validates checksums match

### 2. Build Job
- Builds entire platform after schema validation passes
- Runs integration tests against migrated schema

### 3. Schema Compatibility Job
- Validates Protobuf schemas against Schema Registry
- Ensures Kafka message compatibility

**CI will fail if:**
- Migration checksums don't match
- SQL syntax errors exist
- Migrations are out of order
- New migration modifies an existing migration

---

## Environment-Specific Configuration

### Local Development
```yaml
# application.yml
spring:
  flyway:
    enabled: true
    validate-on-migrate: true
    locations: classpath:db/migration
```

### CI/CD
```bash
# Maven properties (overridden in CI)
-Dflyway.url=jdbc:postgresql://localhost:5432/nexus
-Dflyway.user=nexus
-Dflyway.password=nexus_test
```

### Production
```yaml
# Kubernetes secret
apiVersion: v1
kind: Secret
metadata:
  name: nexus-postgres-creds
data:
  POSTGRES_JDBC_URL: <base64>
  POSTGRES_USER: <base64>
  POSTGRES_PASSWORD: <base64>
```

---

## Schema Consumer Services

These services **consume** the schema but do **not** create migrations:

| Service | Config |
|---------|--------|
| `alert-engine` | `flyway.enabled: false` |
| `audit-service` | `flyway.enabled: false` |
| `query-api` | `flyway.enabled: false` |
| `notification-service` | No PostgreSQL dependency |
| `graph-service` | Uses Neo4j, not PostgreSQL |

**Why?** Single source of truth prevents migration conflicts.

---

## References

- [Flyway Documentation](https://flywaydb.org/documentation/)
- [PostgreSQL Best Practices](https://wiki.postgresql.org/wiki/Don%27t_Do_This)
- [NexusObserver Implementation Plan](../../../doc/implementation_plan.md)
- [CI Workflow Documentation](../../../.github/workflows/README.md)
- [Gap Analysis Report](../../../GAP_ANALYSIS_REPORT.md)

---

## Quick Reference Card

```bash
# View status
mvn flyway:info

# Validate only
mvn flyway:validate

# Apply migrations
mvn flyway:migrate

# Repair checksums
mvn flyway:repair

# Clean database (⚠️ LOCAL ONLY)
mvn flyway:clean
```

**Migration Naming:**
```
V{version}__{description}.sql
V10__add_user_roles.sql
```

**Idempotent Patterns:**
```sql
CREATE TABLE IF NOT EXISTS ...
CREATE INDEX IF NOT EXISTS ...
ALTER TABLE ... ADD COLUMN IF NOT EXISTS ...
```

**Header Template:**
```sql
-- V{N}__{description}.sql
-- Purpose: What this migration does
-- Author: your-name
-- Date: YYYY-MM-DD
-- Rollback: SQL to undo this change
```
