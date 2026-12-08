package com.nexus.alert.service;

import com.nexus.alert.domain.AlertCommand;
import com.nexus.alert.domain.AlertDomainEvent;
import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStateMachine;
import com.nexus.alert.domain.AlertStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AlertStateMachineTest {

    private final AlertStateMachine stateMachine = new AlertStateMachine();

    @Test
    void opensAcknowledgesSuppressesAndResolvesAlert() {
        List<AlertDomainEvent> events = stateMachine.decide(null, new AlertCommand.OpenAlert(
                "alert-1",
                "tenant-a",
                "checkout",
                "trace-1",
                AlertSeverity.CRITICAL,
                "z-score breached",
                12.0d,
                4,
                "event-1",
                List.of("checkout", "payments"),
                List.of(0.1d, 0.2d),
                Instant.EPOCH
        ));
        AlertState opened = stateMachine.fold(events);

        List<AlertDomainEvent> acknowledgedEvents = stateMachine.decide(
                opened,
                new AlertCommand.AcknowledgeAlert("alert-1", "on-call", Instant.EPOCH.plusSeconds(1))
        );
        AlertState acknowledged = stateMachine.fold(concat(events, acknowledgedEvents));

        List<AlertDomainEvent> suppressedEvents = stateMachine.decide(
                acknowledged,
                new AlertCommand.SuppressAlert("alert-1", "incident-1", "correlated", Instant.EPOCH.plusSeconds(2))
        );
        AlertState suppressed = stateMachine.fold(concat(events, acknowledgedEvents, suppressedEvents));

        List<AlertDomainEvent> resolvedEvents = stateMachine.decide(
                suppressed,
                new AlertCommand.ResolveAlert("alert-1", "on-call", Instant.EPOCH.plusSeconds(3))
        );
        AlertState resolved = stateMachine.fold(concat(events, acknowledgedEvents, suppressedEvents, resolvedEvents));

        assertThat(opened.status()).isEqualTo(AlertStatus.OPEN);
        assertThat(acknowledged.status()).isEqualTo(AlertStatus.ACKNOWLEDGED);
        assertThat(suppressed.status()).isEqualTo(AlertStatus.SUPPRESSED);
        assertThat(suppressed.incidentId()).isEqualTo("incident-1");
        assertThat(resolved.status()).isEqualTo(AlertStatus.RESOLVED);
    }

    @SafeVarargs
    private static List<AlertDomainEvent> concat(List<AlertDomainEvent>... eventLists) {
        return java.util.Arrays.stream(eventLists)
                .flatMap(List::stream)
                .toList();
    }
}
