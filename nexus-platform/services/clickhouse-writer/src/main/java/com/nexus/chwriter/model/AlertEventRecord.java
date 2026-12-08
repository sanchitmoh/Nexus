package com.nexus.chwriter.model;

import java.time.Instant;
import java.util.List;

/**
 * Local copy of AlertEventRecord for consuming from alert.events topic.
 * Mirrors com.nexus.alert.service.AlertEventRecord from alert-engine.
 */
public record AlertEventRecord(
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
        List<String> affectedServices,
        Instant emittedAt
) {
    public AlertEventRecord {
        affectedServices = affectedServices == null ? List.of() : List.copyOf(affectedServices);
        emittedAt = emittedAt == null ? Instant.now() : emittedAt;
    }
}
