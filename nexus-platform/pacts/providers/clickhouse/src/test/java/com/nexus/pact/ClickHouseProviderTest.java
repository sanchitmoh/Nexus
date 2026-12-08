package com.nexus.pact;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.clickhouse.ClickHouseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Pact provider verification test for ClickHouse.
 * Verifies that ClickHouse satisfies the contracts defined by Query API.
 */
@Provider("clickhouse")
@PactFolder("../../pacts")
@SpringBootTest(
        classes = ClickHouseProviderTest.TestApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@Testcontainers
public class ClickHouseProviderTest {

    private static final DateTimeFormatter ISO_UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    @Container
    static ClickHouseContainer clickHouseContainer = new ClickHouseContainer("clickhouse/clickhouse-server:24.12")
            .withUsername("nexus")
            .withPassword("nexus_dev");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void registerClickHouseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", clickHouseContainer::getJdbcUrl);
        registry.add("spring.datasource.driver-class-name", () -> "com.clickhouse.jdbc.ClickHouseDriver");
        registry.add("spring.datasource.username", clickHouseContainer::getUsername);
        registry.add("spring.datasource.password", clickHouseContainer::getPassword);
    }

    @BeforeAll
    static void initDatabase() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                clickHouseContainer.getJdbcUrl(),
                clickHouseContainer.getUsername(),
                clickHouseContainer.getPassword());
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE DATABASE IF NOT EXISTS nexus");
        }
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

    @State("events exist for tenant-123")
    public void eventsExistForTenant() {
        ensureEventsTable();
        jdbcTemplate.execute("TRUNCATE TABLE IF EXISTS nexus.events");
        Instant now = Instant.parse("2026-07-21T10:30:00Z");

        jdbcTemplate.update(
                "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, severity, metadata) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "tenant-123", Timestamp.from(now), "span.received", "INFO",
                "{\"service_name\":\"test-service\",\"duration_ms\":150,\"trace_id\":\"5B8EFFF798038103D269B633813FC60C\"}");

        jdbcTemplate.update(
                "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, severity, metadata) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "tenant-123", Timestamp.from(now.plusSeconds(10)), "metric.received", "INFO",
                "{\"service_name\":\"api-gateway\",\"duration_ms\":25,\"trace_id\":\"5B8EFFF798038103D269B633813FC60D\"}");
    }

    @State("events exist for tenant tenant-123")
    public void eventsExistForTenantAlt() {
        ensureEventsTable();
        jdbcTemplate.execute("TRUNCATE TABLE IF EXISTS nexus.events");
        Instant now = Instant.parse("2026-07-20T10:00:00Z");

        jdbcTemplate.update(
                "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, severity, metadata) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "tenant-123", Timestamp.from(now), "user.login", "INFO",
                "{\"service_name\":\"test-service\",\"duration_ms\":150,\"trace_id\":\"5B8EFFF798038103D269B633813FC60C\"}");
    }

    @State("events exist for aggregation")
    public void eventsExistForAggregation() {
        ensureEventsTable();
        jdbcTemplate.execute("TRUNCATE TABLE IF EXISTS nexus.events");
        Instant now = Instant.now();

        jdbcTemplate.update(
                "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, severity, metadata) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "tenant-123", Timestamp.from(now), "user.login", "INFO", "{}");
        jdbcTemplate.update(
                "INSERT INTO nexus.events (event_id, tenant_id, event_time, event_type, severity, metadata) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "tenant-123", Timestamp.from(now), "user.logout", "INFO", "{}");
    }

    @State("no events exist for tenant tenant-999")
    public void noEventsExistForTenant999() {
        ensureEventsTable();
        jdbcTemplate.execute("TRUNCATE TABLE IF EXISTS nexus.events");
    }

    @State("metrics exist for tenant-123")
    public void metricsExistForTenant() {
        jdbcTemplate.execute(
                "CREATE TABLE IF NOT EXISTS nexus.metrics_aggregated_1h ("
                        + "  tenant_id String,"
                        + "  metric_name String,"
                        + "  service_name String,"
                        + "  window_start DateTime,"
                        + "  window_end DateTime,"
                        + "  count UInt64,"
                        + "  sum Float64,"
                        + "  avg Float64,"
                        + "  min Float64,"
                        + "  max Float64,"
                        + "  p50 Float64,"
                        + "  p95 Float64,"
                        + "  p99 Float64"
                        + ") ENGINE = MergeTree() ORDER BY (tenant_id, metric_name, window_start)");
        jdbcTemplate.execute("TRUNCATE TABLE IF EXISTS nexus.metrics_aggregated_1h");

        Instant windowStart = Instant.parse("2026-07-20T10:00:00Z");
        Instant windowEnd = windowStart.plusSeconds(3600);

        jdbcTemplate.update(
                "INSERT INTO nexus.metrics_aggregated_1h "
                        + "(tenant_id, metric_name, service_name, window_start, window_end, count, sum, avg, min, max, p50, p95, p99) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                "tenant-123", "http.request.duration", "api-gateway",
                Timestamp.from(windowStart), Timestamp.from(windowEnd),
                1250L, 15620.5, 12.5, 1.2, 350.8, 10.5, 45.2, 120.3);
    }

    @State("alert events exist for tenant-123")
    public void alertEventsExistForTenant() {
        jdbcTemplate.execute(
                "CREATE TABLE IF NOT EXISTS nexus.alerts ("
                        + "  alert_id UUID,"
                        + "  tenant_id String,"
                        + "  alert_name String,"
                        + "  severity String,"
                        + "  status String,"
                        + "  fired_at DateTime,"
                        + "  service_name String,"
                        + "  labels String,"
                        + "  annotations String"
                        + ") ENGINE = MergeTree() ORDER BY (tenant_id, fired_at)");
        jdbcTemplate.execute("TRUNCATE TABLE IF EXISTS nexus.alerts");

        jdbcTemplate.update(
                "INSERT INTO nexus.alerts "
                        + "(alert_id, tenant_id, alert_name, severity, status, fired_at, service_name, labels, annotations) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "tenant-123", "High Error Rate", "CRITICAL", "FIRING",
                Timestamp.from(Instant.parse("2026-07-21T10:15:00Z")), "checkout-service",
                "{\"environment\":\"production\",\"region\":\"us-east-1\"}",
                "{\"summary\":\"Error rate exceeds 5% threshold\",\"description\":\"Current error rate: 8.5%\"}");
    }

    @State("cleanup")
    public void cleanup() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS nexus.events");
        jdbcTemplate.execute("DROP TABLE IF EXISTS nexus.metrics_aggregated_1h");
        jdbcTemplate.execute("DROP TABLE IF EXISTS nexus.alerts");
    }

    private void ensureEventsTable() {
        jdbcTemplate.execute(
                "CREATE TABLE IF NOT EXISTS nexus.events ("
                        + "  event_id UUID,"
                        + "  tenant_id String,"
                        + "  event_time DateTime64(3, 'UTC'),"
                        + "  event_type String,"
                        + "  severity String,"
                        + "  metadata String"
                        + ") ENGINE = MergeTree() ORDER BY (tenant_id, event_time)");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @RestController
    static class TestApp {

        private final JdbcTemplate jdbc;
        private final ObjectMapper mapper = new ObjectMapper();

        TestApp(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @GetMapping(path = "/api/v1/events", produces = MediaType.APPLICATION_JSON_VALUE)
        List<Map<String, Object>> getEvents(
                @RequestParam(name = "tenant_id") String tenantId,
                @RequestParam(name = "limit", defaultValue = "10") int limit
        ) throws Exception {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT toString(event_id) AS event_id, tenant_id, event_time, event_type, metadata "
                            + "FROM nexus.events WHERE tenant_id = ? ORDER BY event_time DESC LIMIT ?",
                    tenantId, limit);
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("event_id", String.valueOf(row.get("event_id")));
                item.put("tenant_id", String.valueOf(row.get("tenant_id")));
                item.put("event_time", formatUtc(row.get("event_time")));
                item.put("event_type", String.valueOf(row.get("event_type")));
                item.put("metadata", mapper.readValue(String.valueOf(row.get("metadata")), Map.class));
                out.add(item);
            }
            return out;
        }

        @GetMapping(path = "/api/v1/metrics/aggregated", produces = MediaType.APPLICATION_JSON_VALUE)
        List<Map<String, Object>> getMetrics(@RequestParam("tenant_id") String tenantId) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT tenant_id, metric_name, service_name, window_start, window_end, "
                            + "count, sum, avg, min, max, p50, p95, p99 "
                            + "FROM nexus.metrics_aggregated_1h WHERE tenant_id = ?",
                    tenantId);
            for (Map<String, Object> row : rows) {
                row.put("window_start", formatUtc(row.get("window_start")));
                row.put("window_end", formatUtc(row.get("window_end")));
                row.put("count", ((Number) row.get("count")).longValue());
            }
            return rows;
        }

        @GetMapping(path = "/api/v1/alerts", produces = MediaType.APPLICATION_JSON_VALUE)
        List<Map<String, Object>> getAlerts(
                @RequestParam(name = "tenant_id") String tenantId,
                @RequestParam(name = "status") String status,
                @RequestParam(name = "limit", defaultValue = "20") int limit
        ) throws Exception {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT toString(alert_id) AS alert_id, tenant_id, alert_name, severity, status, "
                            + "fired_at, service_name, labels, annotations "
                            + "FROM nexus.alerts WHERE tenant_id = ? AND status = ? LIMIT ?",
                    tenantId, status, limit);
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("alert_id", String.valueOf(row.get("alert_id")));
                item.put("tenant_id", String.valueOf(row.get("tenant_id")));
                item.put("alert_name", String.valueOf(row.get("alert_name")));
                item.put("severity", String.valueOf(row.get("severity")));
                item.put("status", String.valueOf(row.get("status")));
                item.put("fired_at", formatUtc(row.get("fired_at")));
                item.put("service_name", String.valueOf(row.get("service_name")));
                item.put("labels", mapper.readValue(String.valueOf(row.get("labels")), Map.class));
                item.put("annotations", mapper.readValue(String.valueOf(row.get("annotations")), Map.class));
                out.add(item);
            }
            return out;
        }

        @PostMapping(path = "/", produces = MediaType.APPLICATION_JSON_VALUE)
        List<Map<String, Object>> executeRawSql(@RequestBody String sql) {
            String normalized = sql.replace("FROM events", "FROM nexus.events");
            List<Map<String, Object>> rows = jdbc.queryForList(normalized);
            for (Map<String, Object> row : rows) {
                if (row.containsKey("event_time")) {
                    row.put("event_time", formatUtc(row.get("event_time")));
                }
                if (row.containsKey("event_id")) {
                    row.put("event_id", String.valueOf(row.get("event_id")));
                }
                if (row.containsKey("count") && row.get("count") instanceof Number n) {
                    row.put("count", n.longValue());
                }
            }
            return rows;
        }

        private static String formatUtc(Object value) {
            if (value instanceof Timestamp ts) {
                return ISO_UTC.format(ts.toInstant());
            }
            if (value instanceof java.time.LocalDateTime ldt) {
                return ISO_UTC.format(ldt.toInstant(ZoneOffset.UTC));
            }
            if (value instanceof java.time.OffsetDateTime odt) {
                return ISO_UTC.format(odt.toInstant());
            }
            return ISO_UTC.format(Instant.now());
        }
    }
}
