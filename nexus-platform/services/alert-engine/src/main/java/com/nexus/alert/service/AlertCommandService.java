package com.nexus.alert.service;

import com.nexus.alert.domain.AlertCommand;
import com.nexus.alert.domain.AlertDomainEvent;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStateMachine;
import com.nexus.alert.store.AlertEventStore;
import com.nexus.alert.store.AlertSnapshotStore;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class AlertCommandService {

    private final AlertEventStore eventStore;
    private final AlertSnapshotStore snapshotStore;
    private final AlertPriorityQueue priorityQueue;
    private final ApplicationEventPublisher eventPublisher;
    private final AlertStateMachine stateMachine = new AlertStateMachine();

    public AlertCommandService(
            AlertEventStore eventStore,
            AlertSnapshotStore snapshotStore,
            AlertPriorityQueue priorityQueue,
            ApplicationEventPublisher eventPublisher
    ) {
        this.eventStore = eventStore;
        this.snapshotStore = snapshotStore;
        this.priorityQueue = priorityQueue;
        this.eventPublisher = eventPublisher;
    }

    public AlertState handle(AlertCommand command) {
        AlertState currentState = stateMachine.fold(eventStore.load(command.alertId()));
        List<AlertDomainEvent> events = stateMachine.decide(currentState, command);
        eventStore.append(command.alertId(), events);
        List<AlertDomainEvent> stream = eventStore.load(command.alertId());
        AlertState nextState = stateMachine.fold(stream);
        if (nextState != null) {
            snapshotStore.upsert(nextState, stream.size());
            priorityQueue.offer(nextState);
            eventPublisher.publishEvent(toRecord(nextState));
        }
        return nextState;
    }

    private AlertEventRecord toRecord(AlertState alert) {
        return new AlertEventRecord(
                alert.alertId(),
                alert.tenantId(),
                alert.serviceName(),
                alert.routeKey(),
                alert.severity(),
                alert.status(),
                alert.reason(),
                alert.score(),
                alert.blastRadius(),
                alert.sourceEventId(),
                alert.affectedServices(),
                Instant.now()
        );
    }
}
