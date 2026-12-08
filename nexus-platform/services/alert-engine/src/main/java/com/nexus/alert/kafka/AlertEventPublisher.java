package com.nexus.alert.kafka;

import com.nexus.alert.service.AlertEventRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class AlertEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String alertEventsTopic;

    public AlertEventPublisher(
            KafkaTemplate<String, Object> kafkaTemplate,
            @Value("${nexus.kafka.topics.alert-events:alert.events}") String alertEventsTopic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.alertEventsTopic = alertEventsTopic;
    }

    @EventListener
    public void publish(AlertEventRecord record) {
        kafkaTemplate.send(alertEventsTopic, record.alertId(), record).join();
    }
}
