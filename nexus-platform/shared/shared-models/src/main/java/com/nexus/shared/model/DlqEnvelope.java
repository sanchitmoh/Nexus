package com.nexus.shared.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record DlqEnvelope(
        String eventId,
        String tenantId,
        String serviceName,
        String routeKey,
        TelemetrySignal signal,
        String sourceTopic,
        int sourcePartition,
        long sourceOffset,
        String errorCode,
        String errorMessage,
        String errorDetail,
        Instant failedAt,
        TelemetryEvent originalEvent,
        byte[] rawPayload,
        Disposition disposition,
        List<Attempt> attempts,
        Map<String, String> headers
) {
    public DlqEnvelope {
        signal = signal == null ? TelemetrySignal.LOG : signal;
        failedAt = failedAt == null ? Instant.now() : failedAt;
        rawPayload = rawPayload == null ? new byte[0] : rawPayload.clone();
        disposition = disposition == null ? Disposition.PENDING : disposition;
        attempts = attempts == null ? List.of() : List.copyOf(attempts);
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    @Override
    public byte[] rawPayload() {
        return rawPayload.clone();
    }

    public record Attempt(
            int attemptNumber,
            Instant attemptedAt,
            Disposition disposition,
            String actor,
            String note
    ) {
        public Attempt {
            attemptedAt = attemptedAt == null ? Instant.now() : attemptedAt;
            disposition = disposition == null ? Disposition.PENDING : disposition;
            actor = actor == null ? "" : actor.trim();
            note = note == null ? "" : note.trim();
        }
    }

    public enum Disposition {
        PENDING,
        REPLAYED,
        DISCARDED
    }
}
