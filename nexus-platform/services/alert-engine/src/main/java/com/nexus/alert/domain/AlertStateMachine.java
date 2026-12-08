package com.nexus.alert.domain;

import java.util.ArrayList;
import java.util.List;

public final class AlertStateMachine {

    public List<AlertDomainEvent> decide(AlertState currentState, AlertCommand command) {
        if (command instanceof AlertCommand.OpenAlert openAlert) {
            if (currentState != null && currentState.open()) {
                return List.of();
            }
            return List.of(new AlertDomainEvent.AlertOpened(
                    openAlert.alertId(),
                    openAlert.tenantId(),
                    openAlert.serviceName(),
                    openAlert.routeKey(),
                    openAlert.severity(),
                    openAlert.reason(),
                    openAlert.score(),
                    openAlert.blastRadius(),
                    openAlert.sourceEventId(),
                    openAlert.affectedServices(),
                    openAlert.embedding(),
                    openAlert.occurredAt()
            ));
        }
        if (currentState == null) {
            return List.of();
        }
        if (command instanceof AlertCommand.AcknowledgeAlert acknowledgeAlert
                && currentState.status() == AlertStatus.OPEN) {
            return List.of(new AlertDomainEvent.AlertAcknowledged(
                    acknowledgeAlert.alertId(),
                    acknowledgeAlert.actor(),
                    acknowledgeAlert.occurredAt()
            ));
        }
        if (command instanceof AlertCommand.SuppressAlert suppressAlert
                && currentState.status() != AlertStatus.RESOLVED) {
            return List.of(new AlertDomainEvent.AlertSuppressed(
                    suppressAlert.alertId(),
                    suppressAlert.incidentId(),
                    suppressAlert.reason(),
                    suppressAlert.occurredAt()
            ));
        }
        if (command instanceof AlertCommand.ResolveAlert resolveAlert
                && currentState.status() != AlertStatus.RESOLVED) {
            return List.of(new AlertDomainEvent.AlertResolved(
                    resolveAlert.alertId(),
                    resolveAlert.actor(),
                    resolveAlert.occurredAt()
            ));
        }
        return List.of();
    }

    public AlertState fold(List<AlertDomainEvent> events) {
        AlertState state = null;
        for (AlertDomainEvent event : events) {
            state = apply(state, event);
        }
        return state;
    }

    public List<AlertState> foldStreams(List<List<AlertDomainEvent>> streams) {
        List<AlertState> states = new ArrayList<>();
        for (List<AlertDomainEvent> stream : streams) {
            AlertState state = fold(stream);
            if (state != null) {
                states.add(state);
            }
        }
        return states;
    }

    public AlertState apply(AlertState currentState, AlertDomainEvent event) {
        if (event instanceof AlertDomainEvent.AlertOpened opened) {
            return new AlertState(
                    opened.alertId(),
                    opened.tenantId(),
                    opened.serviceName(),
                    opened.routeKey(),
                    opened.severity(),
                    AlertStatus.OPEN,
                    opened.reason(),
                    opened.score(),
                    opened.blastRadius(),
                    opened.sourceEventId(),
                    "",
                    opened.affectedServices(),
                    opened.embedding(),
                    opened.occurredAt(),
                    opened.occurredAt()
            );
        }
        if (currentState == null) {
            return null;
        }
        if (event instanceof AlertDomainEvent.AlertAcknowledged acknowledged) {
            return withStatus(currentState, AlertStatus.ACKNOWLEDGED, "", acknowledged.occurredAt());
        }
        if (event instanceof AlertDomainEvent.AlertSuppressed suppressed) {
            return withStatus(currentState, AlertStatus.SUPPRESSED, suppressed.incidentId(), suppressed.occurredAt());
        }
        if (event instanceof AlertDomainEvent.AlertResolved resolved) {
            return withStatus(currentState, AlertStatus.RESOLVED, currentState.incidentId(), resolved.occurredAt());
        }
        return currentState;
    }

    private AlertState withStatus(AlertState state, AlertStatus status, String incidentId, java.time.Instant updatedAt) {
        return new AlertState(
                state.alertId(),
                state.tenantId(),
                state.serviceName(),
                state.routeKey(),
                state.severity(),
                status,
                state.reason(),
                state.score(),
                state.blastRadius(),
                state.sourceEventId(),
                incidentId == null ? "" : incidentId,
                state.affectedServices(),
                state.embedding(),
                state.openedAt(),
                updatedAt
        );
    }
}
