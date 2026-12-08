package com.nexus.ingestion.service;

import com.nexus.ingestion.kafka.DlqPublisher;
import com.nexus.ingestion.kafka.TelemetryPublisher;
import com.nexus.ingestion.rate.RedisLuaRateLimiter;
import com.nexus.ingestion.dedupe.RotatingBloomFilterDeduplicator;
import com.nexus.ingestion.routing.ConsistentHashRouter;
import com.nexus.ingestion.routing.RoutingDecision;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class TelemetryIngestionProcessor {

    private final RedisLuaRateLimiter rateLimiter;
    private final RotatingBloomFilterDeduplicator deduplicator;
    private final ConsistentHashRouter router;
    private final TelemetryPublisher telemetryPublisher;
    private final DlqPublisher dlqPublisher;

    public TelemetryIngestionProcessor(
            RedisLuaRateLimiter rateLimiter,
            RotatingBloomFilterDeduplicator deduplicator,
            ConsistentHashRouter router,
            TelemetryPublisher telemetryPublisher,
            DlqPublisher dlqPublisher
    ) {
        this.rateLimiter = rateLimiter;
        this.deduplicator = deduplicator;
        this.router = router;
        this.telemetryPublisher = telemetryPublisher;
        this.dlqPublisher = dlqPublisher;
    }

    public IngestionResult ingest(List<? extends TelemetryEvent> events) {
        IngestionResult result = new IngestionResult();

        for (TelemetryEvent event : events) {
            String validationError = validate(event);

            if (validationError != null) {
                routeToDlq(event, "VALIDATION_FAILED", validationError);
                result.incrementRejected();
                result.incrementDlqRouted();
                continue;
            }

            if (!rateLimiter.tryAcquire(event.tenantId(), 1)) {
                result.incrementRateLimited();
                continue;
            }

            if (deduplicator.isDuplicate(event)) {
                result.incrementDuplicates();
                continue;
            }

            RoutingDecision routingDecision = router.route(event);

            try {
                telemetryPublisher.publish(event, routingDecision);
                result.incrementAccepted();
            } catch (RuntimeException exception) {
                routeToDlq(event, "KAFKA_PUBLISH_FAILED", exception.getMessage());
                result.incrementRejected();
                result.incrementDlqRouted();
            }
        }

        return result;
    }

    private String validate(TelemetryEvent event) {
        if (event.tenantId().isBlank()) {
            return "tenant_id is required";
        }
        if (event.serviceName().isBlank()) {
            return "service_name is required";
        }
        if (event.eventId().isBlank()) {
            return "event_id is required";
        }

        if (event instanceof TelemetryEvent.SpanTelemetryEvent span) {
            if (span.traceId().isBlank()) {
                return "trace_id is required for spans";
            }
            if (span.spanId().isBlank()) {
                return "span_id is required for spans";
            }
            if (span.operationName().isBlank()) {
                return "operation_name is required for spans";
            }
        }

        if (event instanceof TelemetryEvent.MetricTelemetryEvent metric && metric.metricName().isBlank()) {
            return "metric_name is required for metrics";
        }

        if (event instanceof TelemetryEvent.LogTelemetryEvent log && log.body().isBlank()) {
            return "body is required for logs";
        }

        return null;
    }

    private void routeToDlq(TelemetryEvent event, String errorCode, String errorDetail) {
        RoutingDecision sourceRouting = router.route(event);
        DlqEnvelope envelope = new DlqEnvelope(
                event.eventId(),
                event.tenantId(),
                event.serviceName(),
                event.routeKey(),
                event.signal(),
                sourceRouting.topic(),
                sourceRouting.partition(),
                -1L,
                errorCode,
                "Telemetry event routed to DLQ by ingestion-gateway",
                errorDetail == null ? "" : errorDetail,
                Instant.now(),
                event,
                new byte[0],
                DlqEnvelope.Disposition.PENDING,
                List.of(new DlqEnvelope.Attempt(1, Instant.now(), DlqEnvelope.Disposition.PENDING, "ingestion-gateway", errorCode)),
                Map.of(
                        "signal", event.signal().name(),
                        "error_code", errorCode
                )
        );
        dlqPublisher.publish(envelope);
    }
}
