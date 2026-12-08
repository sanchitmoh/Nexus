package com.nexus.ingestion.kafka;

import com.nexus.ingestion.routing.ConsistentHashRouter;
import com.nexus.ingestion.routing.RoutingDecision;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TenantRoutingKey;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class DlqPublisher {

    private final KafkaTemplate<TenantRoutingKey, DlqEnvelope> dlqKafkaTemplate;
    private final ConsistentHashRouter router;

    public DlqPublisher(
            @Qualifier("dlqKafkaTemplate") KafkaTemplate<TenantRoutingKey, DlqEnvelope> dlqKafkaTemplate,
            ConsistentHashRouter router
    ) {
        this.dlqKafkaTemplate = dlqKafkaTemplate;
        this.router = router;
    }

    public void publish(DlqEnvelope envelope) {
        RoutingDecision routingDecision = router.routeDlq(envelope);
        dlqKafkaTemplate.send(
                routingDecision.topic(),
                routingDecision.partition(),
                envelope.failedAt().toEpochMilli(),
                new TenantRoutingKey(envelope.tenantId(), envelope.signal(), envelope.routeKey()),
                envelope
        ).join();
    }
}
