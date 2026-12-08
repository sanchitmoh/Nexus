package com.nexus.alert.kafka;

import com.nexus.alert.correlation.IncidentEvent;
import com.nexus.alert.store.IncidentStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class IncidentEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final IncidentStore incidentStore;
    private final String incidentEventsTopic;

    public IncidentEventPublisher(
            KafkaTemplate<String, Object> kafkaTemplate,
            IncidentStore incidentStore,
            @Value("${nexus.kafka.topics.incident-events:incident.events}") String incidentEventsTopic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.incidentStore = incidentStore;
        this.incidentEventsTopic = incidentEventsTopic;
    }

    public void publish(IncidentEvent event) {
        // Persist before publishing: a Kafka failure must not lose a recorded incident.
        incidentStore.save(event);
        kafkaTemplate.send(incidentEventsTopic, event.incidentId(), event).join();
    }
}
