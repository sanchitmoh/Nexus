package com.nexus.alert.service;

import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.domain.AlertStatus;
import java.time.Instant;
import java.util.List;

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
