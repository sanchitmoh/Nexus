package com.nexus.alert.domain;

import java.time.Instant;
import java.util.List;

public record AlertState(
        String alertId,
        String tenantId,
        String serviceName,
        String routeKey,
        AlertSeverity severity,
        AlertStatus status,
        String reason,
        double score,
        int blastRadius,
        String sourceEventId,
        String incidentId,
        List<String> affectedServices,
        List<Double> embedding,
        Instant openedAt,
        Instant updatedAt
) {
    public AlertState {
        severity = severity == null ? AlertSeverity.INFO : severity;
        status = status == null ? AlertStatus.OPEN : status;
        affectedServices = affectedServices == null ? List.of() : List.copyOf(affectedServices);
        embedding = embedding == null ? List.of() : List.copyOf(embedding);
        openedAt = openedAt == null ? Instant.now() : openedAt;
        updatedAt = updatedAt == null ? openedAt : updatedAt;
    }

    public boolean open() {
        return status == AlertStatus.OPEN || status == AlertStatus.ACKNOWLEDGED;
    }
}
