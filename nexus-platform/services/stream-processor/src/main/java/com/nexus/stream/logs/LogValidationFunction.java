package com.nexus.stream.logs;

import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import com.nexus.stream.kafka.RawTelemetryRecord;
import java.time.Instant;
import java.util.Map;
import org.apache.flink.streaming.api.functions.ProcessFunction;
import org.apache.flink.util.Collector;
import org.apache.flink.util.OutputTag;

public final class LogValidationFunction extends ProcessFunction<RawTelemetryRecord, TelemetryEvent.LogTelemetryEvent> {

    public static final OutputTag<DlqEnvelope> DLQ_TAG = new OutputTag<>("unparseable-logs-dlq") {};

    @Override
    public void processElement(RawTelemetryRecord record, Context context, Collector<TelemetryEvent.LogTelemetryEvent> out) {
        if (record.malformed()) {
            context.output(DLQ_TAG, dlq(record, "log.decode_failed", record.errorMessage(), null));
            return;
        }
        if (!(record.event() instanceof TelemetryEvent.LogTelemetryEvent log)) {
            return;
        }
        if (log.tenantId().isBlank() || log.body().isBlank()) {
            context.output(DLQ_TAG, dlq(record, "log.invalid", "log tenant and body are required", log));
            return;
        }
        out.collect(log);
    }

    private DlqEnvelope dlq(RawTelemetryRecord record, String errorCode, String errorMessage, TelemetryEvent originalEvent) {
        TelemetryEvent event = originalEvent == null ? record.event() : originalEvent;
        return new DlqEnvelope(
                event == null ? "" : event.eventId(),
                event == null ? "" : event.tenantId(),
                event == null ? "" : event.serviceName(),
                event == null ? "" : event.routeKey(),
                TelemetrySignal.LOG,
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
