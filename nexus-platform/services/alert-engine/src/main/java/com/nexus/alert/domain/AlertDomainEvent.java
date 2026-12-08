package com.nexus.alert.domain;

import java.time.Instant;
import java.util.List;

public sealed interface AlertDomainEvent permits AlertDomainEvent.AlertOpened,
        AlertDomainEvent.AlertAcknowledged,
        AlertDomainEvent.AlertSuppressed,
        AlertDomainEvent.AlertResolved {

    String alertId();

    Instant occurredAt();

    record AlertOpened(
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
    ) implements AlertDomainEvent {
        public AlertOpened {
            affectedServices = affectedServices == null ? List.of() : List.copyOf(affectedServices);
            embedding = embedding == null ? List.of() : List.copyOf(embedding);
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }

    record AlertAcknowledged(String alertId, String actor, Instant occurredAt) implements AlertDomainEvent {
        public AlertAcknowledged {
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }

    record AlertSuppressed(String alertId, String incidentId, String reason, Instant occurredAt) implements AlertDomainEvent {
        public AlertSuppressed {
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }

    record AlertResolved(String alertId, String actor, Instant occurredAt) implements AlertDomainEvent {
        public AlertResolved {
            occurredAt = occurredAt == null ? Instant.now() : occurredAt;
        }
    }
}
