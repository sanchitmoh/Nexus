package com.nexus.chwriter.kafka;

import com.nexus.chwriter.model.AlertEventRecord;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import com.nexus.shared.model.TenantRoutingKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Routes records this service cannot land in ClickHouse to the per-signal DLQ topics,
 * reusing the platform {@link DlqEnvelope} contract so {@code dlq-inspector} can replay them.
 */
@Component
public class ChWriterDlqPublisher {

    private final KafkaTemplate<TenantRoutingKey, DlqEnvelope> dlqTemplate;

    public ChWriterDlqPublisher(
            @Qualifier("dlqKafkaTemplate") KafkaTemplate<TenantRoutingKey, DlqEnvelope> dlqTemplate) {
        this.dlqTemplate = dlqTemplate;
    }

    /** Payload that decoded as neither protobuf nor JSON — DLQ the raw bytes. */
    public void publishDecodeFailure(String sourceTopic, int partition, long offset, byte[] payload, String error) {
        TelemetrySignal signal = signalOf(sourceTopic);
        DlqEnvelope envelope = new DlqEnvelope(
                "", "", "", "", signal, sourceTopic, partition, offset,
                "DECODE_FAILED", error, null, Instant.now(),
                null, payload, DlqEnvelope.Disposition.PENDING, List.of(), Map.of());
        send(signal, "", envelope);
    }

    /** Well-formed event that ClickHouse rejected — DLQ the reconstructed event. */
    public void publishInsertFailure(String sourceTopic, TelemetryEvent event, String error) {
        DlqEnvelope envelope = new DlqEnvelope(
                event.eventId(), event.tenantId(), event.serviceName(), event.routeKey(), event.signal(),
                sourceTopic, -1, -1L, "CLICKHOUSE_INSERT_FAILED", error, null, Instant.now(),
                event, null, DlqEnvelope.Disposition.PENDING, List.of(), Map.of());
        send(event.signal(), event.routeKey(), envelope);
    }

    /** Well-formed alert that ClickHouse rejected — DLQ the alert event. */
    public void publishInsertFailure(String sourceTopic, AlertEventRecord alert, String error) {
        DlqEnvelope envelope = new DlqEnvelope(
                alert.alertId(), alert.tenantId(), alert.serviceName(), alert.routeKey(), TelemetrySignal.ALERT,
                sourceTopic, -1, -1L, "CLICKHOUSE_INSERT_FAILED", error, null, Instant.now(),
                null, null, DlqEnvelope.Disposition.PENDING, List.of(), Map.of());
        send(TelemetrySignal.ALERT, alert.routeKey(), envelope);
    }

    private void send(TelemetrySignal signal, String routeKey, DlqEnvelope envelope) {
        dlqTemplate.send(dlqTopic(signal), new TenantRoutingKey(envelope.tenantId(), signal, routeKey), envelope).join();
    }

    private static String dlqTopic(TelemetrySignal signal) {
        return switch (signal) {
            case TRACE -> "raw.traces.dlq";
            case METRIC -> "raw.metrics.dlq";
            case LOG -> "raw.logs.dlq";
            case ALERT -> "alert.events.dlq";
        };
    }

    private static TelemetrySignal signalOf(String topic) {
        if (topic.contains("metrics")) {
            return TelemetrySignal.METRIC;
        }
        if (topic.contains("logs")) {
            return TelemetrySignal.LOG;
        }
        return TelemetrySignal.TRACE;
    }
}
