package com.nexus.alert.store;

import com.nexus.alert.domain.AlertDomainEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** In-memory adapter. Active under the {@code inmemory} profile and in unit tests. */
@Component
@Profile("inmemory")
public class InMemoryAlertEventStore implements AlertEventStore {

    private final Map<String, List<AlertDomainEvent>> streams = new ConcurrentHashMap<>();

    @Override
    public List<AlertDomainEvent> load(String alertId) {
        return List.copyOf(streams.getOrDefault(alertId, List.of()));
    }

    @Override
    public List<List<AlertDomainEvent>> loadAll() {
        return streams.values().stream()
                .map(List::copyOf)
                .toList();
    }

    @Override
    public void append(String alertId, List<AlertDomainEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        streams.compute(alertId, (unused, currentEvents) -> {
            List<AlertDomainEvent> nextEvents = new ArrayList<>(currentEvents == null ? List.of() : currentEvents);
            nextEvents.addAll(events);
            return nextEvents;
        });
    }
}
