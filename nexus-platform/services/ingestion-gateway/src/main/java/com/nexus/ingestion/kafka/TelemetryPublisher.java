package com.nexus.ingestion.kafka;

import com.nexus.ingestion.routing.RoutingDecision;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TenantRoutingKey;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class TelemetryPublisher {

    private final KafkaTemplate<TenantRoutingKey, TelemetryEvent> telemetryKafkaTemplate;

    public TelemetryPublisher(
            @Qualifier("telemetryKafkaTemplate") KafkaTemplate<TenantRoutingKey, TelemetryEvent> telemetryKafkaTemplate
    ) {
        this.telemetryKafkaTemplate = telemetryKafkaTemplate;
    }

    public void publish(TelemetryEvent event, RoutingDecision routingDecision) {
        telemetryKafkaTemplate.send(
                routingDecision.topic(),
                routingDecision.partition(),
                event.observedAt().toEpochMilli(),
                event.routingKey(),
                event
        ).join();
    }
}
