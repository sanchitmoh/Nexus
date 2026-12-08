package com.nexus.ingestion.routing;

public record RoutingDecision(
        String topic,
        int partition
) {
}
