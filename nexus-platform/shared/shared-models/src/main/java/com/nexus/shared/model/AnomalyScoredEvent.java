package com.nexus.shared.model;

import java.time.Instant;
import java.util.Map;

public record AnomalyScoredEvent(
        String tenantId,
        String serviceName,
        String eventId,
        String routeKey,
        Instant observedAt,
        String sourceEventId,
        double score,
        String modelName,
        String reason,
        TelemetryEvent sourceEvent,
        Map<String, String> dimensions
) {
    public AnomalyScoredEvent {
        observedAt = observedAt == null ? Instant.now() : observedAt;
        dimensions = dimensions == null ? Map.of() : Map.copyOf(dimensions);
    }
}
