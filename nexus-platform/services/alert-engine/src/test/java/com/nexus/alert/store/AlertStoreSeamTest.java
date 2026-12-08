package com.nexus.alert.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.alert.domain.AlertCommand;
import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.service.AlertCommandService;
import com.nexus.alert.service.AlertPriorityQueue;
import com.nexus.alert.service.AlertQueryService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Deletion test for the store seam: wire the command/query services against the in-memory
 * adapters only (no Postgres, no Spring). If this passes, the seam is real — the Postgres
 * adapters can be deleted and the aggregate still works.
 */
class AlertStoreSeamTest {

    private final AlertEventStore eventStore = new InMemoryAlertEventStore();
    private final AlertSnapshotStore snapshotStore = new InMemoryAlertSnapshotStore();
    private final AlertPriorityQueue priorityQueue = new AlertPriorityQueue();
    private final AlertCommandService command =
            new AlertCommandService(eventStore, snapshotStore, priorityQueue, event -> {});
    private final AlertQueryService query =
            new AlertQueryService(eventStore, snapshotStore, priorityQueue);

    @Test
    void commandWritesSnapshotAndQueryReadsOpenAlerts() {
        command.handle(open("alert-1"));

        assertThat(query.findById("alert-1")).isPresent();
        assertThat(query.openAlerts("tenant-a")).extracting("alertId").containsExactly("alert-1");
    }

    @Test
    void resolvedAlertDropsOutOfOpenSnapshot() {
        command.handle(open("alert-2"));
        command.handle(new AlertCommand.ResolveAlert("alert-2", "ops", Instant.now()));

        assertThat(query.openAlerts("tenant-a")).isEmpty();
        assertThat(query.findById("alert-2")).isPresent();
    }

    @Test
    void inMemoryIncidentStoreEnforcesTenantIsolation() {
        InMemoryIncidentStore store = new InMemoryIncidentStore();
        com.nexus.alert.correlation.IncidentEvent a = new com.nexus.alert.correlation.IncidentEvent(
                "inc-a", "tenant-a", "s-a", List.of(), List.of(), 0.9, Instant.now(), "a");
        com.nexus.alert.correlation.IncidentEvent b = new com.nexus.alert.correlation.IncidentEvent(
                "inc-b", "tenant-b", "s-b", List.of(), List.of(), 0.9, Instant.now(), "b");
        store.save(a);
        store.save(b);

        assertThat(store.findByTenant("tenant-a")).containsExactly(a);
        assertThat(store.findByTenant("tenant-b")).containsExactly(b);
        assertThat(store.findByTenant("tenant-c")).isEmpty();
    }

    private static AlertCommand.OpenAlert open(String alertId) {
        return new AlertCommand.OpenAlert(
                alertId, "tenant-a", "checkout", "rk-1", AlertSeverity.CRITICAL,
                "z-score breach", 0.95, 3, "evt-1", List.of("checkout"), List.of(), Instant.now());
    }
}
