package com.nexus.stream.logs;

import java.time.Instant;
import java.util.Map;

public record PatternMatchEvent(
        String tenantId,
        String serviceName,
        String environment,
        String eventId,
        String alertId,
        String patternId,
        String pattern,
        String severity,
        String description,
        String logBody,
        Instant observedAt,
        Map<String, String> dimensions
) {
    public PatternMatchEvent {
        observedAt = observedAt == null ? Instant.now() : observedAt;
        dimensions = dimensions == null ? Map.of() : Map.copyOf(dimensions);
    }
}
