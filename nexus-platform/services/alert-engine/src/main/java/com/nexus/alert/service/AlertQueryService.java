package com.nexus.alert.service;

import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStateMachine;
import com.nexus.alert.store.AlertEventStore;
import com.nexus.alert.store.AlertSnapshotStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class AlertQueryService {

    private final AlertEventStore eventStore;
    private final AlertSnapshotStore snapshotStore;
    private final AlertPriorityQueue priorityQueue;
    private final AlertStateMachine stateMachine = new AlertStateMachine();

    public AlertQueryService(
            AlertEventStore eventStore,
            AlertSnapshotStore snapshotStore,
            AlertPriorityQueue priorityQueue
    ) {
        this.eventStore = eventStore;
        this.snapshotStore = snapshotStore;
        this.priorityQueue = priorityQueue;
    }

    public Optional<AlertState> findById(String alertId) {
        return Optional.ofNullable(stateMachine.fold(eventStore.load(alertId)));
    }

    public List<AlertState> openAlerts(String tenantId) {
        return snapshotStore.loadOpen(tenantId);
    }

    public List<AlertState> priorityQueue(String tenantId, int limit) {
        return priorityQueue.top(tenantId, limit);
    }

    /**
     * Internal method for correlation engine background processing.
     * Loads open alerts across all tenants. NOT exposed via REST API.
     * The correlation engine groups by tenant and processes each tenant's alerts separately.
     */
    public List<AlertState> allOpenAlertsForCorrelation() {
        return snapshotStore.loadAllOpenForSystemUse();
    }
}
