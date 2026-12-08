package com.nexus.alert.domain;

import java.time.Instant;
import java.util.List;

public sealed interface AlertCommand permits AlertCommand.OpenAlert,
        AlertCommand.AcknowledgeAlert,
        AlertCommand.SuppressAlert,
        AlertCommand.ResolveAlert {

    String alertId();

    record OpenAlert(
            String alertId,
            String tenantId,
            String serviceName,
            String routeKey,
            AlertSeverity severity,
            String reason,
            double score,
            int blastRadius,
            String sourceEventId,
            List<String> affectedServices,
            List<Double> embedding,
            Instant occurredAt
    ) implements AlertCommand {
        public OpenAlert {
            affectedServices = affectedServices == null ? List.of() : List.copyOf(affectedServices);
            embedding = embedding == null ? List.of() : List.copyOf(embedding);
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }

    record AcknowledgeAlert(String alertId, String actor, Instant occurredAt) implements AlertCommand {
        public AcknowledgeAlert {
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }

    record SuppressAlert(String alertId, String incidentId, String reason, Instant occurredAt) implements AlertCommand {
        public SuppressAlert {
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }

    record ResolveAlert(String alertId, String actor, Instant occurredAt) implements AlertCommand {
        public ResolveAlert {
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }
}
