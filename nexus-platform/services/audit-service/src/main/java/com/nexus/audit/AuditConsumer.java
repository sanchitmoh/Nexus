package com.nexus.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.audit.port.AuditPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** 
 * Records incident and alert events to the audit ledger via the port interface.
 * Payload string is hashed verbatim. Works with both PostgreSQL and Fabric backends.
 */
@Component
public class AuditConsumer {

    private static final Logger log = LoggerFactory.getLogger(AuditConsumer.class);

    private final AuditPort auditPort;
    private final ObjectMapper mapper = new ObjectMapper();

    public AuditConsumer(AuditPort auditPort) {
        this.auditPort = auditPort;
        log.info("AuditConsumer initialized with backend: {}", auditPort.getBackendType());
    }

    @KafkaListener(topics = "${nexus.kafka.topics.incident-events:incident.events}", groupId = "audit-service")
    public void onIncident(String payload) {
        record("INCIDENT", "incidentId", payload);
    }

    @KafkaListener(topics = "${nexus.kafka.topics.alert-events:alert.events}", groupId = "audit-service")
    public void onAlert(String payload) {
        record("ALERT", "alertId", payload);
    }

    private void record(String aggregateType, String idField, String payload) {
        try {
            JsonNode node = mapper.readTree(payload);
            String tenantId = node.path("tenantId").asText("");
            if (tenantId.isBlank()) {
                log.warn("skipping {} event with no tenantId", aggregateType);
                return;
            }
            String aggregateId = node.hasNonNull(idField) ? node.get(idField).asText() : null;
            String chainHash = auditPort.append(new AuditEvent(tenantId, aggregateType, aggregateId, "RECORDED", payload));
            log.debug("Recorded {} event: aggregateId={}, chainHash={}, backend={}", 
                     aggregateType, aggregateId, chainHash, auditPort.getBackendType());
        } catch (Exception failure) {
            log.warn("skipping unparseable {} event: {}", aggregateType, failure.getMessage());
        }
    }
}
