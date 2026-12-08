package com.nexus.ingestion.routing;

import com.google.common.hash.Hashing;
import com.nexus.ingestion.config.NexusIngestionProperties;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

@Component
public class ConsistentHashRouter {

    private final NexusIngestionProperties properties;

    public ConsistentHashRouter(NexusIngestionProperties properties) {
        this.properties = properties;
    }

    public RoutingDecision route(TelemetryEvent event) {
        return route(event.routingKey().asStableString(), event.signal(), false);
    }

    public RoutingDecision routeDlq(DlqEnvelope envelope) {
        String key = envelope.tenantId() + "|" + envelope.signal().name() + "|" + envelope.routeKey();
        return route(key, envelope.signal(), true);
    }

    private RoutingDecision route(String stableKey, TelemetrySignal signal, boolean dlq) {
        String topic = topicFor(signal, dlq);
        int partitions = partitionCountFor(signal, dlq);
        int partition = Hashing.consistentHash(
                Hashing.murmur3_32_fixed().hashString(stableKey, StandardCharsets.UTF_8).asInt(),
                partitions
        );
        return new RoutingDecision(topic, partition);
    }

    private String topicFor(TelemetrySignal signal, boolean dlq) {
        NexusIngestionProperties.Topics topics = properties.getKafka().getTopics();

        return switch (signal) {
            case TRACE -> dlq ? topics.getTracesDlq() : topics.getTraces();
            case METRIC -> dlq ? topics.getMetricsDlq() : topics.getMetrics();
            case LOG -> dlq ? topics.getLogsDlq() : topics.getLogs();
            case ALERT -> dlq ? topics.getAlertsDlq() : topics.getAlerts();
        };
    }

    private int partitionCountFor(TelemetrySignal signal, boolean dlq) {
        NexusIngestionProperties.Routing routing = properties.getKafka().getRouting();

        return switch (signal) {
            case TRACE -> dlq ? routing.getTracesDlqPartitions() : routing.getTracesPartitions();
            case METRIC -> dlq ? routing.getMetricsDlqPartitions() : routing.getMetricsPartitions();
            case LOG -> dlq ? routing.getLogsDlqPartitions() : routing.getLogsPartitions();
            case ALERT -> dlq ? routing.getAlertsDlqPartitions() : routing.getAlertsPartitions();
        };
    }
}
