package com.nexus.alert.store;

import com.nexus.alert.domain.AlertState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** In-memory adapter. Active under the {@code inmemory} profile and in unit tests. */
@Component
@Profile("inmemory")
public class InMemoryAlertSnapshotStore implements AlertSnapshotStore {

    private final Map<String, AlertState> snapshots = new ConcurrentHashMap<>();

    @Override
    public Optional<AlertState> load(String alertId) {
        return Optional.ofNullable(snapshots.get(alertId));
    }

    @Override
    public List<AlertState> loadOpen(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        return snapshots.values().stream()
                .filter(AlertState::open)
                .filter(alert -> tenantId.equals(alert.tenantId()))
                .toList();
    }

    @Override
    public List<AlertState> loadAllOpenForSystemUse() {
        return snapshots.values().stream()
                .filter(AlertState::open)
                .toList();
    }

    @Override
    public void upsert(AlertState state, int version) {
        snapshots.put(state.alertId(), state);
    }
}
