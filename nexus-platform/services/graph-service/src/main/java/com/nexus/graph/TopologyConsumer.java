package com.nexus.graph;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Turns topology.changes events ({tenantId, source, target}) into graph edges. */
@Component
public class TopologyConsumer {

    private static final Logger log = LoggerFactory.getLogger(TopologyConsumer.class);

    private final TopologyGraph graph;
    private final ObjectMapper mapper = new ObjectMapper();

    public TopologyConsumer(TopologyGraph graph) {
        this.graph = graph;
    }

    @KafkaListener(topics = "${nexus.kafka.topics.topology-changes:topology.changes}", groupId = "graph-service")
    public void onMessage(String payload) {
        try {
            JsonNode node = mapper.readTree(payload);
            String tenant = node.path("tenantId").asText("");
            String from = node.path("source").asText("");
            String to = node.path("target").asText("");
            if (tenant.isBlank() || from.isBlank() || to.isBlank()) {
                log.warn("skipping topology event missing tenantId/source/target: {}", payload);
                return;
            }
            graph.upsertEdge(tenant, from, to);
        } catch (Exception failure) {
            log.warn("skipping unparseable topology event: {}", failure.getMessage());
        }
    }
}
