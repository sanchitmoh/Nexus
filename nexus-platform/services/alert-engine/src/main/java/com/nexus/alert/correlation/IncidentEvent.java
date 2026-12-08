package com.nexus.alert.correlation;

import java.time.Instant;
import java.util.List;

public record IncidentEvent(
        String incidentId,
        String tenantId,
        String primaryService,
        List<String> alertIds,
        List<String> affectedServices,
        double maxScore,
        Instant openedAt,
        String reason
) {
    public IncidentEvent {
        alertIds = alertIds == null ? List.of() : List.copyOf(alertIds);
        affectedServices = affectedServices == null ? List.of() : List.copyOf(affectedServices);
        openedAt = openedAt == null ? Instant.now() : openedAt;
    }
}
