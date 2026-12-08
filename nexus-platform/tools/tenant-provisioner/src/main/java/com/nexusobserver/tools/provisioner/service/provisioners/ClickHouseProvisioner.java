package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;

/**
 * Provisions ClickHouse tables for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClickHouseProvisioner {

    private final DataSource clickHouseDataSource;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();
        var config = request.getConfig();
        var retentionDays = config != null && config.getRetentionDays() != null 
            ? config.getRetentionDays() : 90;

        log.info("Provisioning ClickHouse table for tenant_id={}", tenantId);

        var jdbcTemplate = new JdbcTemplate(clickHouseDataSource);
        var tableName = String.format("events_%s", tenantId.replace("-", "_"));

        try {
            // Create tenant-specific events table
            var createTableSql = String.format("""
                CREATE TABLE IF NOT EXISTS nexus.%s
                (
                    event_id String,
                    tenant_id String DEFAULT '%s',
                    event_time DateTime64(3, 'UTC'),
                    event_type LowCardinality(String),
                    severity LowCardinality(String),
                    source_system LowCardinality(String),
                    payload String,
                    tags Map(String, String),
                    created_at DateTime64(3, 'UTC') DEFAULT now64(3)
                )
                ENGINE = MergeTree()
                PARTITION BY toYYYYMM(event_time)
                ORDER BY (tenant_id, event_time, event_type)
                TTL event_time + INTERVAL %d DAY DELETE
                SETTINGS index_granularity = 8192
                """, tableName, tenantId, retentionDays);

            jdbcTemplate.execute(createTableSql);

            // Create materialized view for hourly aggregations
            var mvName = String.format("mv_event_type_hourly_%s", tenantId.replace("-", "_"));
            var createMvSql = String.format("""
                CREATE MATERIALIZED VIEW IF NOT EXISTS nexus.%s
                ENGINE = SummingMergeTree()
                PARTITION BY toYYYYMM(event_hour)
                ORDER BY (tenant_id, event_hour, event_type)
                AS SELECT
                    tenant_id,
                    toStartOfHour(event_time) AS event_hour,
                    event_type,
                    count() AS event_count,
                    uniq(event_id) AS unique_events
                FROM nexus.%s
                GROUP BY tenant_id, event_hour, event_type
                """, mvName, tableName);

            jdbcTemplate.execute(createMvSql);

            log.info("Created ClickHouse table and MV for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("clickhouse_table")
                    .resourceId(tableName)
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail(String.format("Table: %s, MV: %s, Retention: %d days", tableName, mvName, retentionDays))
                    .build();

        } catch (Exception e) {
            log.error("ClickHouse provisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to provision ClickHouse table", e);
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        log.info("Deprovisioning ClickHouse table for tenant_id={}", tenantId);

        var jdbcTemplate = new JdbcTemplate(clickHouseDataSource);
        var tableName = String.format("events_%s", tenantId.replace("-", "_"));
        var mvName = String.format("mv_event_type_hourly_%s", tenantId.replace("-", "_"));

        try {
            jdbcTemplate.execute(String.format("DROP TABLE IF EXISTS nexus.%s", mvName));
            jdbcTemplate.execute(String.format("DROP TABLE IF EXISTS nexus.%s", tableName));

            log.info("Dropped ClickHouse table and MV for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("clickhouse_table")
                    .resourceId(tableName)
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail("Table and MV dropped")
                    .build();

        } catch (Exception e) {
            log.error("ClickHouse deprovisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to deprovision ClickHouse table", e);
        }
    }

    public boolean validate(String tenantId) {
        var jdbcTemplate = new JdbcTemplate(clickHouseDataSource);
        var tableName = String.format("events_%s", tenantId.replace("-", "_"));

        try {
            var sql = "SELECT count() FROM system.tables WHERE database = 'nexus' AND name = ?";
            var count = jdbcTemplate.queryForObject(sql, Integer.class, tableName);
            return count != null && count > 0;
        } catch (Exception e) {
            log.error("ClickHouse validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
