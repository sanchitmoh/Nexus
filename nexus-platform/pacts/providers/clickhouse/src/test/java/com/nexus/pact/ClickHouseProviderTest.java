package com.nexus.pact;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.ClickHouseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.UUID;

/**
 * Pact provider verification test for ClickHouse.
 * 
 * Verifies that ClickHouse satisfies the contracts defined by consumers
 * (Query API, etc.).
 */
@Provider("clickhouse")
@PactFolder("../../../pacts")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
public class ClickHouseProviderTest {

    @Container
    static ClickHouseContainer clickHouseContainer = new ClickHouseContainer("clickhouse/clickhouse-server:24.12")
            .withInitScript("init-schema.sql");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void registerClickHouseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", clickHouseContainer::getJdbcUrl);
        registry.add("spring.datasource.username", clickHouseContainer::getUsername);
        registry.add("spring.datasource.password", clickHouseContainer::getPassword);
    }

    @BeforeEach
    void setup(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }

    /**
     * State handler: Seed ClickHouse with events for tenant-123
     */
    @State("events exist for tenant-123")
    public void eventsExistForTenant() {
        // Create table if not exists
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS nexus.events (" +
            "  event_id UUID," +
            "  tenant_id String," +
            "  event_time DateTime64(9)," +
            "  event_type String," +
            "  metadata String" +
            ") ENGINE = MergeTree()" +
            "ORDER BY (tenant_id, event_time)"
        );

        // Insert test events
        String eventId1 = UUID.randomUUID().toString();
        String eventId2 = UUID.randomUUID().toString();
        Instant now = Instant.now();

        jdbcTemplate.update(
            "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, metadata) VALUES (?, ?, ?, ?, ?)",
            UUID.fromString(eventId1),
            "tenant-123",
            now,
            "span.received",
            "{\"service_name\":\"test-service\",\"duration_ms\":150,\"trace_id\":\"5B8EFFF798038103D269B633813FC60C\"}"
        );

        jdbcTemplate.update(
            "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, metadata) VALUES (?, ?, ?, ?, ?)",
            UUID.fromString(eventId2),
            "tenant-123",
            now.plusSeconds(10),
            "metric.received",
            "{\"service_name\":\"api-gateway\",\"metric_name\":\"http.request.duration\"}"
        );
    }

    /**
     * State handler: Seed ClickHouse with aggregated metrics for tenant-123
     */
    @State("metrics exist for tenant-123")
    public void metricsExistForTenant() {
        // Create aggregated metrics table
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS nexus.metrics_aggregated_1h (" +
            "  tenant_id String," +
            "  metric_name String," +
            "  service_name String," +
            "  window_start DateTime," +
            "  window_end DateTime," +
            "  count UInt64," +
            "  sum Float64," +
            "  avg Float64," +
            "  min Float64," +
            "  max Float64," +
            "  p50 Float64," +
            "  p95 Float64," +
            "  p99 Float64" +
            ") ENGINE = MergeTree()" +
            "ORDER BY (tenant_id, metric_name, window_start)"
        );

        // Insert test aggregated metrics
        Instant windowStart = Instant.parse("2026-07-20T10:00:00Z");
        Instant windowEnd = windowStart.plusSeconds(3600);

        jdbcTemplate.update(
            "INSERT INTO nexus.metrics_aggregated_1h " +
            "(tenant_id, metric_name, service_name, window_start, window_end, count, sum, avg, min, max, p50, p95, p99) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            "tenant-123",
            "http.request.duration",
            "api-gateway",
            windowStart,
            windowEnd,
            1250L,
            15620.5,
            12.5,
            1.2,
            350.8,
            10.5,
            45.2,
            120.3
        );
    }

    /**
     * State handler: Seed ClickHouse with alert events for tenant-123
     */
    @State("alert events exist for tenant-123")
    public void alertEventsExistForTenant() {
        // Create alerts table
        jdbcTemplate.execute(
            "CREATE TABLE IF NOT EXISTS nexus.alerts (" +
            "  alert_id UUID," +
            "  tenant_id String," +
            "  alert_name String," +
            "  severity String," +
            "  status String," +
            "  fired_at DateTime," +
            "  service_name String," +
            "  labels String," +
            "  annotations String" +
            ") ENGINE = MergeTree()" +
            "ORDER BY (tenant_id, fired_at)"
        );

        // Insert test alert
        jdbcTemplate.update(
            "INSERT INTO nexus.alerts " +
            "(alert_id, tenant_id, alert_name, severity, status, fired_at, service_name, labels, annotations) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(),
            "tenant-123",
            "High Error Rate",
            "CRITICAL",
            "FIRING",
            Instant.parse("2026-07-21T10:15:00Z"),
            "checkout-service",
            "{\"environment\":\"production\",\"region\":\"us-east-1\"}",
            "{\"summary\":\"Error rate exceeds 5% threshold\",\"description\":\"Current error rate: 8.5%\"}"
        );
    }

    /**
     * Cleanup after each state
     */
    @State("cleanup")
    public void cleanup() {
        try {
            jdbcTemplate.execute("DROP TABLE IF EXISTS nexus.events");
            jdbcTemplate.execute("DROP TABLE IF EXISTS nexus.metrics_aggregated_1h");
            jdbcTemplate.execute("DROP TABLE IF EXISTS nexus.alerts");
        } catch (Exception e) {
            // Ignore cleanup errors
        }
    }
}
