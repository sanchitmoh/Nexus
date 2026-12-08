package com.nexus.shared.model;

import java.time.Instant;
import java.util.Map;

public record KafkaEnvelope<T>(
        String topic,
        TenantRoutingKey key,
        Integer partition,
        Instant createdAt,
        Map<String, String> headers,
        T payload
) {
    public KafkaEnvelope {
        createdAt = createdAt == null ? Instant.now() : createdAt;
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
}
