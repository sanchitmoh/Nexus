package com.nexus.alert.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.alert.correlation.IncidentEvent;
import com.nexus.alert.domain.AlertDomainEvent;
import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** Integration test for the Postgres store adapters against a real Postgres (Testcontainers). */
@Testcontainers
class PostgresAlertStoreIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    static JdbcTemplate jdbc;
    static PostgresAlertEventStore eventStore;
    static PostgresAlertSnapshotStore snapshotStore;
    static PostgresIncidentStore incidentStore;

    @BeforeAll
    static void setUp() throws Exception {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        ds.setDriverClassName("org.postgresql.Driver");
        jdbc = new JdbcTemplate(ds);
        try (var connection = ds.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/alert-store-it.sql"));
        }
        AlertJsonCodec codec = new AlertJsonCodec();
        eventStore = new PostgresAlertEventStore(jdbc, codec);
        snapshotStore = new PostgresAlertSnapshotStore(jdbc, codec);
        incidentStore = new PostgresIncidentStore(jdbc, codec);
    }

    @Test
    void appendsAndReloadsEventStreamInOrderWithMonotonicVersions() {
        eventStore.append("alert-es-1", List.of(
                opened("alert-es-1", "tenant-a"),
                new AlertDomainEvent.AlertAcknowledged("alert-es-1", "ops", Instant.now())));
        eventStore.append("alert-es-1", List.of(
                new AlertDomainEvent.AlertResolved("alert-es-1", "ops", Instant.now())));

        List<AlertDomainEvent> stream = eventStore.load("alert-es-1");

        assertThat(stream).hasSize(3);
        assertThat(stream.get(0)).isInstanceOf(AlertDomainEvent.AlertOpened.class);
        assertThat(stream.get(2)).isInstanceOf(AlertDomainEvent.AlertResolved.class);
        Integer maxVersion = jdbc.queryForObject(
                "SELECT MAX(version) FROM alert_events WHERE alert_id = ?", Integer.class, "alert-es-1");
        assertThat(maxVersion).isEqualTo(3);
    }

    @Test
    void snapshotLoadOpenReturnsOnlyOpenOrAcknowledgedForTenant() {
        snapshotStore.upsert(state("alert-open", AlertStatus.OPEN), 1);
        snapshotStore.upsert(state("alert-ack", AlertStatus.ACKNOWLEDGED), 1);
        snapshotStore.upsert(state("alert-resolved", AlertStatus.RESOLVED), 1);

        assertThat(snapshotStore.loadOpen("tenant-a"))
                .extracting(AlertState::alertId)
                .contains("alert-open", "alert-ack")
                .doesNotContain("alert-resolved");
    }

    @Test
    void snapshotUpsertReplacesInPlace() {
        snapshotStore.upsert(state("alert-upsert", AlertStatus.OPEN), 1);
        snapshotStore.upsert(state("alert-upsert", AlertStatus.RESOLVED), 2);

        assertThat(snapshotStore.load("alert-upsert")).isPresent()
                .get().extracting(AlertState::status).isEqualTo(AlertStatus.RESOLVED);
    }

    @Test
    void incidentSaveProvisionsTenantAndReconstructsLosslessly() {
        IncidentEvent incident = new IncidentEvent(
                "incident-it-1", "tenant-it", "checkout",
                List.of("alert-1", "alert-2"), List.of("checkout", "payments"),
                0.93, Instant.parse("2026-07-05T12:00:00Z"), "correlated 2 alerts");

        incidentStore.save(incident);

        assertThat(incidentStore.findByTenant("tenant-it")).contains(incident);
        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM incidents WHERE severity = 'CRITICAL'", Integer.class);
        assertThat(rows).isGreaterThanOrEqualTo(1);
    }

    @Test
    void incidentFindByTenantEnforcesTenantIsolation() {
        IncidentEvent tenantA = new IncidentEvent(
                "incident-it-tenant-a", "tenant-a", "checkout",
                List.of("alert-a1"), List.of("checkout"),
                0.93, Instant.parse("2026-07-05T12:00:00Z"), "correlated alert for tenant A");
        IncidentEvent tenantB = new IncidentEvent(
                "incident-it-tenant-b", "tenant-b", "payments",
                List.of("alert-b1"), List.of("payments"),
                0.85, Instant.parse("2026-07-05T12:05:00Z"), "correlated alert for tenant B");

        incidentStore.save(tenantA);
        incidentStore.save(tenantB);

        List<IncidentEvent> resultsA = incidentStore.findByTenant("tenant-a");
        assertThat(resultsA).extracting(IncidentEvent::incidentId).contains("incident-it-tenant-a");
        assertThat(resultsA).extracting(IncidentEvent::incidentId).doesNotContain("incident-it-tenant-b");

        List<IncidentEvent> resultsB = incidentStore.findByTenant("tenant-b");
        assertThat(resultsB).extracting(IncidentEvent::incidentId).contains("incident-it-tenant-b");
        assertThat(resultsB).extracting(IncidentEvent::incidentId).doesNotContain("incident-it-tenant-a");

        List<IncidentEvent> resultsNone = incidentStore.findByTenant("non-existent-tenant");
        assertThat(resultsNone).isEmpty();
    }

    private static AlertDomainEvent.AlertOpened opened(String alertId, String tenantId) {
        return new AlertDomainEvent.AlertOpened(
                alertId, tenantId, "checkout", "rk-1", AlertSeverity.CRITICAL,
                "breach", 0.95, 3, "evt-1", List.of("checkout"), List.of(0.1), Instant.now());
    }

    private static AlertState state(String alertId, AlertStatus status) {
        return new AlertState(
                alertId, "tenant-a", "checkout", "rk-1", AlertSeverity.ERROR, status,
                "reason", 0.8, 2, "evt-1", null, List.of("checkout"), List.of(), Instant.now(), Instant.now());
    }
}
