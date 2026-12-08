package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.UUID;

/**
 * Provisions PostgreSQL schema and user for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostgresProvisioner {

    private final DataSource postgresDataSource;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();
        var schemaName = String.format("tenant_%s", tenantId.replace("-", "_"));
        var userName = String.format("%s_app", tenantId.replace("-", "_"));
        var password = UUID.randomUUID().toString();

        log.info("Provisioning PostgreSQL schema for tenant_id={}", tenantId);

        var jdbcTemplate = new JdbcTemplate(postgresDataSource);

        try {
            // Create schema
            jdbcTemplate.execute(String.format("CREATE SCHEMA IF NOT EXISTS %s", schemaName));

            // Create user (may already exist)
            try {
                jdbcTemplate.execute(String.format("CREATE USER %s WITH PASSWORD '%s'", userName, password));
            } catch (Exception e) {
                if (e.getMessage() != null && e.getMessage().contains("already exists")) {
                    log.warn("PostgreSQL user {} already exists", userName);
                } else {
                    throw e;
                }
            }

            // Grant permissions
            jdbcTemplate.execute(String.format("GRANT USAGE ON SCHEMA %s TO %s", schemaName, userName));
            jdbcTemplate.execute(String.format("GRANT ALL ON ALL TABLES IN SCHEMA %s TO %s", schemaName, userName));
            jdbcTemplate.execute(String.format("ALTER DEFAULT PRIVILEGES IN SCHEMA %s GRANT ALL ON TABLES TO %s", schemaName, userName));

            // Create config table
            jdbcTemplate.execute(String.format("""
                CREATE TABLE IF NOT EXISTS %s.config (
                    key VARCHAR(255) PRIMARY KEY,
                    value JSONB NOT NULL,
                    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
                )
                """, schemaName));

            // Create alert_rules table
            jdbcTemplate.execute(String.format("""
                CREATE TABLE IF NOT EXISTS %s.alert_rules (
                    rule_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                    name VARCHAR(255) NOT NULL,
                    condition JSONB NOT NULL,
                    actions JSONB NOT NULL,
                    enabled BOOLEAN DEFAULT true,
                    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
                )
                """, schemaName));

            log.info("Created PostgreSQL schema and user for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("postgres_schema")
                    .resourceId(schemaName)
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail(String.format("Schema: %s, User: %s (password in secrets)", schemaName, userName))
                    .build();

        } catch (Exception e) {
            log.error("PostgreSQL provisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to provision PostgreSQL schema", e);
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        log.info("Deprovisioning PostgreSQL schema for tenant_id={}", tenantId);

        var schemaName = String.format("tenant_%s", tenantId.replace("-", "_"));
        var userName = String.format("%s_app", tenantId.replace("-", "_"));

        var jdbcTemplate = new JdbcTemplate(postgresDataSource);

        try {
            // Drop schema (cascade drops all tables)
            jdbcTemplate.execute(String.format("DROP SCHEMA IF EXISTS %s CASCADE", schemaName));

            // Drop user
            try {
                jdbcTemplate.execute(String.format("DROP USER IF EXISTS %s", userName));
            } catch (Exception e) {
                log.warn("Failed to drop user {}: {}", userName, e.getMessage());
            }

            log.info("Dropped PostgreSQL schema and user for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("postgres_schema")
                    .resourceId(schemaName)
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail("Schema and user dropped")
                    .build();

        } catch (Exception e) {
            log.error("PostgreSQL deprovisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to deprovision PostgreSQL schema", e);
        }
    }

    public boolean validate(String tenantId) {
        var schemaName = String.format("tenant_%s", tenantId.replace("-", "_"));

        var jdbcTemplate = new JdbcTemplate(postgresDataSource);

        try {
            var sql = "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = ?";
            var count = jdbcTemplate.queryForObject(sql, Integer.class, schemaName);
            return count != null && count > 0;
        } catch (Exception e) {
            log.error("PostgreSQL validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
