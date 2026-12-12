package com.nexus.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class AuditLedgerIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    static JdbcTemplate jdbc;
    static AuditLedger ledger;

    @BeforeAll
    static void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        ds.setDriverClassName("org.postgresql.Driver");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS pgcrypto");
        jdbc.execute("CREATE TABLE tenants (tenant_id UUID PRIMARY KEY, tenant_key VARCHAR(64) UNIQUE, "
                + "display_name VARCHAR(128))");
        jdbc.execute("CREATE TABLE audit_ledger (audit_event_id BIGSERIAL PRIMARY KEY, tenant_id UUID NOT NULL, "
                + "aggregate_type VARCHAR(64), aggregate_id UUID, action VARCHAR(64), payload JSONB, "
                + "payload_hash CHAR(64), prev_hash CHAR(64), chain_hash CHAR(64), "
                + "recorded_at TIMESTAMPTZ DEFAULT NOW())");
        // Real transaction boundary so pg_advisory_xact_lock holds until commit.
        var txManager = new DataSourceTransactionManager(ds);
        ledger = new AuditLedger(jdbc, new TransactionTemplate(txManager));
    }

    @Test
    void buildsIntactChainAndDetectsTamper() {
        for (int i = 0; i < 5; i++) {
            ledger.append(new AuditEvent("tenant-x", "INCIDENT", null, "RECORDED",
                    "{\"tenantId\":\"tenant-x\",\"n\":" + i + "}"));
        }
        assertThat(ledger.verify("tenant-x")).isTrue();

        // Tamper: mutate a stored payload without recomputing hashes.
        // Scope to tenant-x to avoid interfering with other tenants' data
        jdbc.update("UPDATE audit_ledger SET payload = '{\"tampered\":true}'::jsonb "
                + "WHERE audit_event_id = (SELECT MIN(al.audit_event_id) FROM audit_ledger al "
                + "JOIN tenants t ON al.tenant_id = t.tenant_id WHERE t.tenant_key = 'tenant-x')");
        assertThat(ledger.verify("tenant-x")).isFalse();
    }

    @Test
    void concurrentAppendsForOneTenantStayValid() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<String>> futures = java.util.stream.IntStream.range(0, 40)
                .mapToObj(i -> pool.submit(() -> ledger.append(new AuditEvent(
                        "tenant-c", "INCIDENT", null, "RECORDED", "{\"tenantId\":\"tenant-c\",\"n\":" + i + "}"))))
                .toList();
        for (Future<String> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(ledger.verify("tenant-c")).isTrue();
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM audit_ledger al JOIN tenants t ON al.tenant_id = t.tenant_id "
                        + "WHERE t.tenant_key = 'tenant-c'", Integer.class);
        assertThat(count).isEqualTo(40);
    }
}
