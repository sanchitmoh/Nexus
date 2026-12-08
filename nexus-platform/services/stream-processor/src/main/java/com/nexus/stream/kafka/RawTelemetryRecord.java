package com.nexus.stream.kafka;

import com.nexus.shared.model.TelemetryEvent;
import java.time.Instant;
import java.util.Arrays;

public record RawTelemetryRecord(
        String topic,
        int partition,
        long offset,
        Instant receivedAt,
        TelemetryEvent event,
        byte[] rawPayload,
        String errorMessage
) {

    public RawTelemetryRecord {
        receivedAt = receivedAt == null ? Instant.now() : receivedAt;
        rawPayload = rawPayload == null ? new byte[0] : Arrays.copyOf(rawPayload, rawPayload.length);
        errorMessage = errorMessage == null ? "" : errorMessage;
    }

    public static RawTelemetryRecord valid(String topic, int partition, long offset, TelemetryEvent event, byte[] rawPayload) {
        return new RawTelemetryRecord(topic, partition, offset, Instant.now(), event, rawPayload, "");
    }

    public static RawTelemetryRecord malformed(String topic, int partition, long offset, byte[] rawPayload, String errorMessage) {
        return new RawTelemetryRecord(topic, partition, offset, Instant.now(), null, rawPayload, errorMessage);
    }

    public boolean malformed() {
        return event == null || !errorMessage.isBlank();
    }

    @Override
    public byte[] rawPayload() {
        return Arrays.copyOf(rawPayload, rawPayload.length);
    }
}
