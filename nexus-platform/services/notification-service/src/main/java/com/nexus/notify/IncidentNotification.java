package com.nexus.notify;

/** The subset of the incident.events JSON that notifications use. Unknown fields are ignored. */
public record IncidentNotification(
        String incidentId,
        String tenantId,
        String primaryService,
        double maxScore,
        String reason
) {
}
