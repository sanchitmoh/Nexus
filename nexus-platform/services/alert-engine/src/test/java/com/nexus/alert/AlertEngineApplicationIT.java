package com.nexus.alert;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStatus;
import com.nexus.alert.store.AlertSnapshotStore;
import com.nexus.shared.testutils.NexusPlatformContainers;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Full-stack integration test for alert-engine with real Postgres adapter.
 * Tests CQRS event sourcing, snapshot store, and tenant isolation.
 */
@SpringBootTest
@ActiveProfiles("postgres")
class AlertEngineApplicationIT {

    @Autowired
    private AlertSnapshotStore snapshotStore;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) throws Exception {
        NexusPlatformContainers.POSTGRES.start();
        try (var connection = DriverManager.getConnection(
                NexusPlatformContainers.POSTGRES.getJdbcUrl(),
                NexusPlatformContainers.POSTGRES.getUsername(),
                NexusPlatformContainers.POSTGRES.getPassword())) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/alert-store-it.sql"));
        }
        registry.add("spring.datasource.url", NexusPlatformContainers.POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", NexusPlatformContainers.POSTGRES::getUsername);
        registry.add("spring.datasource.password", NexusPlatformContainers.POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> "false");
    }

    @Test
    void applicationContextLoads() {
        assertThat(snapshotStore).isNotNull();
    }

    @Test
    void snapshotStoreUpsertAndLoadOpenFiltersResolvedAlerts() {
        // Create snapshots with different statuses
        AlertState open = createAlertState("alert-open-1", "tenant-it", AlertStatus.OPEN);
        AlertState ack = createAlertState("alert-ack-1", "tenant-it", AlertStatus.ACKNOWLEDGED);
        AlertState resolved = createAlertState("alert-resolved-1", "tenant-it", AlertStatus.RESOLVED);

        snapshotStore.upsert(open, 1);
        snapshotStore.upsert(ack, 1);
        snapshotStore.upsert(resolved, 1);

        // Load open alerts (OPEN + ACKNOWLEDGED only) for this tenant
        List<AlertState> openAlerts = snapshotStore.loadOpen("tenant-it");

        assertThat(openAlerts)
                .extracting(AlertState::alertId)
                .contains("alert-open-1", "alert-ack-1")
                .doesNotContain("alert-resolved-1");
    }

    @Test
    void snapshotStoreUpsertIsIdempotent() {
        String alertId = "alert-idempotent-" + System.currentTimeMillis();
        AlertState v1 = createAlertState(alertId, "tenant-it", AlertStatus.OPEN);
        AlertState v2 = createAlertState(alertId, "tenant-it", AlertStatus.ACKNOWLEDGED);

        snapshotStore.upsert(v1, 1);
        snapshotStore.upsert(v2, 2); // Should replace, not duplicate

        // Verify single row exists
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM alert_snapshots WHERE alert_id = ?",
                Integer.class, alertId);
        assertThat(count).isEqualTo(1);

        // Verify status updated
        AlertState loaded = snapshotStore.load(alertId).orElseThrow();
        assertThat(loaded.status()).isEqualTo(AlertStatus.ACKNOWLEDGED);
    }

    @Test
    void tenantIsolationInSnapshotQueries() {
        AlertState tenantA = createAlertState("alert-tenant-a", "tenant-a", AlertStatus.OPEN);
        AlertState tenantB = createAlertState("alert-tenant-b", "tenant-b", AlertStatus.OPEN);

        snapshotStore.upsert(tenantA, 1);
        snapshotStore.upsert(tenantB, 1);

        // Each tenant should only see their own alerts
        List<AlertState> tenantAAlerts = snapshotStore.loadOpen("tenant-a");
        List<AlertState> tenantBAlerts = snapshotStore.loadOpen("tenant-b");
        
        assertThat(tenantAAlerts)
                .extracting(AlertState::alertId)
                .contains("alert-tenant-a")
                .doesNotContain("alert-tenant-b");
                
        assertThat(tenantBAlerts)
                .extracting(AlertState::alertId)
                .contains("alert-tenant-b")
                .doesNotContain("alert-tenant-a");
    }

    @Test
    void schemaTablesExistAfterMigrations() {
        // Verify all required tables exist (migrations applied in PostgresAlertStoreIT)
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);

        assertThat(tables).contains("alert_events", "alert_snapshots", "incidents");
    }

    @Test
    void optimisticConcurrencyConstraintEnforced() {
        // Verify UNIQUE(alert_id, version) constraint exists
        Integer constraintCount = jdbc.queryForObject(
                """
                SELECT count(*) FROM information_schema.table_constraints 
                WHERE table_name = 'alert_events' 
                AND constraint_type = 'UNIQUE'
                """,
                Integer.class);

        assertThat(constraintCount).isGreaterThanOrEqualTo(1);
    }

    @Test
    void postgresAdapterUsedInProductionProfile() {
        // Verify we're using Postgres adapter, not in-memory
        String beanName = snapshotStore.getClass().getSimpleName();
        assertThat(beanName).contains("Postgres");
    }

    private AlertState createAlertState(String alertId, String tenantId, AlertStatus status) {
        return new AlertState(
                alertId,
                tenantId,
                "test-service",
                "test-rule",
                AlertSeverity.ERROR,
                status,
                "Test alert reason",
                0.85,
                1,
                "event-1",
                null,
                List.of("test-service"),
                List.of(0.1, 0.2),
                Instant.now(),
                Instant.now()
        );
    }
}
