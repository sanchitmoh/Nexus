package com.nexus.stream.anomaly;

import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import com.nexus.stream.kafka.RawTelemetryRecord;
import java.time.Instant;
import java.util.Map;
import org.apache.flink.streaming.api.functions.ProcessFunction;
import org.apache.flink.util.Collector;
import org.apache.flink.util.OutputTag;

public final class SpanValidationFunction extends ProcessFunction<RawTelemetryRecord, TelemetryEvent.SpanTelemetryEvent> {

    public static final OutputTag<DlqEnvelope> DLQ_TAG = new OutputTag<>("corrupt-spans-dlq") {};

    @Override
    public void processElement(RawTelemetryRecord record, Context context, Collector<TelemetryEvent.SpanTelemetryEvent> out) {
        if (record.malformed()) {
            context.output(DLQ_TAG, dlq(record, "span.decode_failed", record.errorMessage(), null));
            return;
        }
        if (!(record.event() instanceof TelemetryEvent.SpanTelemetryEvent span)) {
            return;
        }
        if (span.tenantId().isBlank() || span.spanId().isBlank() || span.durationNanos() < 0L) {
            context.output(DLQ_TAG, dlq(record, "span.invalid", "span tenant, id, and non-negative duration are required", span));
            return;
        }
        out.collect(span);
    }

    private DlqEnvelope dlq(RawTelemetryRecord record, String errorCode, String errorMessage, TelemetryEvent originalEvent) {
        TelemetryEvent event = originalEvent == null ? record.event() : originalEvent;
        return new DlqEnvelope(
                event == null ? "" : event.eventId(),
                event == null ? "" : event.tenantId(),
                event == null ? "" : event.serviceName(),
                event == null ? "" : event.routeKey(),
                TelemetrySignal.TRACE,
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
