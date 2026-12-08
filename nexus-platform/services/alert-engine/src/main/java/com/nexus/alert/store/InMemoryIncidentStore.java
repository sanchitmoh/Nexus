package com.nexus.alert.store;

import com.nexus.alert.correlation.IncidentEvent;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** In-memory adapter. Active under the {@code inmemory} profile and in unit tests. */
@Component
@Profile("inmemory")
public class InMemoryIncidentStore implements IncidentStore {

    private final Map<String, IncidentEvent> incidents = new ConcurrentHashMap<>();

    @Override
    public void save(IncidentEvent incident) {
        incidents.put(incident.incidentId(), incident);
    }

    @Override
    public List<IncidentEvent> findByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        return incidents.values().stream()
                .filter(i -> tenantId.equals(i.tenantId()))
                .toList();
    }
}
