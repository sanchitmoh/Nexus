package com.nexus.stream.metrics;

import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import com.nexus.stream.kafka.RawTelemetryRecord;
import java.time.Instant;
import java.util.Map;
import org.apache.flink.streaming.api.functions.ProcessFunction;
import org.apache.flink.util.Collector;
import org.apache.flink.util.OutputTag;

public final class MetricValidationFunction extends ProcessFunction<RawTelemetryRecord, TelemetryEvent.MetricTelemetryEvent> {

    public static final OutputTag<DlqEnvelope> DLQ_TAG = new OutputTag<>("malformed-metrics-dlq") {};

    @Override
    public void processElement(RawTelemetryRecord record, Context context, Collector<TelemetryEvent.MetricTelemetryEvent> out) {
        if (record.malformed()) {
            context.output(DLQ_TAG, dlq(record, "metric.decode_failed", record.errorMessage(), null));
            return;
        }
        if (!(record.event() instanceof TelemetryEvent.MetricTelemetryEvent metric)) {
            return;
        }
        if (metric.tenantId().isBlank() || metric.metricName().isBlank() || !Double.isFinite(metric.value())) {
            context.output(DLQ_TAG, dlq(record, "metric.invalid", "metric tenant, name, and finite value are required", metric));
            return;
        }
        out.collect(metric);
    }

    private DlqEnvelope dlq(
            RawTelemetryRecord record,
            String errorCode,
            String errorMessage,
            TelemetryEvent originalEvent
    ) {
        TelemetryEvent event = originalEvent == null ? record.event() : originalEvent;
        return new DlqEnvelope(
                event == null ? "" : event.eventId(),
                event == null ? "" : event.tenantId(),
                event == null ? "" : event.serviceName(),
                event == null ? "" : event.routeKey(),
                TelemetrySignal.METRIC,
                record.topic(),
                record.partition(),
                record.offset(),
                errorCode,
                errorMessage,
                "",
                Instant.now(),
                event,
                record.rawPayload(),
                DlqEnvelope.Disposition.PENDING,
                null,
                Map.of()
        );
    }
}
