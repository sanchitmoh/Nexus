package com.nexus.alert.store;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nexus.alert.correlation.IncidentEvent;
import com.nexus.alert.domain.AlertDomainEvent;
import com.nexus.alert.domain.AlertState;
import java.io.UncheckedIOException;
import org.springframework.stereotype.Component;

/**
 * (De)serialises alert aggregate types to/from JSON for JSONB columns. The concrete
 * event type is carried out-of-band in the {@code event_type} column, so no polymorphic
 * type tags are embedded in the payload and the domain records stay Jackson-annotation free.
 */
@Component
public class AlertJsonCodec {

    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    public String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    public AlertDomainEvent eventFromJson(String eventType, String json) {
        Class<? extends AlertDomainEvent> type = switch (eventType) {
            case "AlertOpened" -> AlertDomainEvent.AlertOpened.class;
            case "AlertAcknowledged" -> AlertDomainEvent.AlertAcknowledged.class;
            case "AlertSuppressed" -> AlertDomainEvent.AlertSuppressed.class;
            case "AlertResolved" -> AlertDomainEvent.AlertResolved.class;
            default -> throw new IllegalArgumentException("Unknown alert event type: " + eventType);
        };
        return readValue(json, type);
    }

    public AlertState stateFromJson(String json) {
        return readValue(json, AlertState.class);
    }

    public IncidentEvent incidentFromJson(String json) {
        return readValue(json, IncidentEvent.class);
    }

    private <T> T readValue(String json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
