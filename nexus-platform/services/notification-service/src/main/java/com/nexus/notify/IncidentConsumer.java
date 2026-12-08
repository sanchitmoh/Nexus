package com.nexus.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Consumes incident.events JSON, dedups by incident id, and hands each new incident to the sink. */
@Component
public class IncidentConsumer {

    private static final Logger log = LoggerFactory.getLogger(IncidentConsumer.class);

    private final ObjectMapper mapper;
    private final Consumer<IncidentNotification> sink;
    // ponytail: unbounded — fine for one instance/low volume. Swap for a Redis SETNX if it grows or scales out.
    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    public IncidentConsumer(ObjectMapper incidentMapper, Consumer<IncidentNotification> notificationSink) {
        this.mapper = incidentMapper;
        this.sink = notificationSink;
    }

    @KafkaListener(topics = "${nexus.kafka.topics.incident-events:incident.events}", groupId = "notification-service")
    public void onMessage(String payload) {
        handle(payload);
    }

    /** Returns true if the incident was newly delivered, false if it was a duplicate or unparseable. */
    boolean handle(String payload) {
        IncidentNotification incident;
        try {
            incident = mapper.readValue(payload, IncidentNotification.class);
        } catch (Exception parseFailure) {
            log.warn("skipping unparseable incident event: {}", parseFailure.getMessage());
            return false;
        }
        if (!seen.add(incident.incidentId())) {
            return false;
        }
        sink.accept(incident);
        return true;
    }
}
