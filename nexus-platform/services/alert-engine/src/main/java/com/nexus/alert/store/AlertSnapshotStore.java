package com.nexus.alert.store;

import com.nexus.alert.domain.AlertState;
import java.util.List;
import java.util.Optional;

/**
 * Fold checkpoint: the current {@link AlertState} per alert. Lets {@code openAlerts()}
 * read an indexed row set instead of replaying every event stream. Always derivable
 * from {@link AlertEventStore}; never the source of truth.
 */
public interface AlertSnapshotStore {

    Optional<AlertState> load(String alertId);

    /** Snapshots whose status is OPEN or ACKNOWLEDGED, filtered by tenant. */
    List<AlertState> loadOpen(String tenantId);

    /**
     * Internal method for system operations like correlation engine.
     * Loads all open alerts across all tenants. NOT exposed via REST API.
     * The correlation engine groups by tenant internally.
     */
    List<AlertState> loadAllOpenForSystemUse();

    /** Insert-or-replace the snapshot for an alert. {@code version} = folded event count. */
    void upsert(AlertState state, int version);
}
