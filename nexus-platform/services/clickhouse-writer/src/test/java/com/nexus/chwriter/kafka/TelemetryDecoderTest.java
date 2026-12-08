package com.nexus.chwriter.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.SpanTelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.StatusCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Decoder falls back to JSON when the payload is not schema-registry protobuf. */
class TelemetryDecoderTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private TelemetryDecoder decoder;

    @BeforeEach
    void setUp() {
        decoder = new TelemetryDecoder("http://localhost:8081");
        decoder.init();
    }

    @Test
    void decodesJsonSpanViaFallback() throws Exception {
        SpanTelemetryEvent span = new SpanTelemetryEvent(
                "tenant-a", "checkout", "prod", "evt-1", "trace-1", Instant.parse("2026-07-05T10:00:00Z"),
                "trace-1", "span-1", "", "op", Instant.parse("2026-07-05T10:00:00Z"), 1_000_000L,
                null, StatusCode.OK, "", Map.of("k", "v"), Map.of("r", "s"), Map.of());
        byte[] payload = mapper.writeValueAsBytes(span);

        TelemetryEvent decoded = decoder.decode("raw.traces", payload);

        assertThat(decoded).isInstanceOf(SpanTelemetryEvent.class);
        assertThat(((SpanTelemetryEvent) decoded).traceId()).isEqualTo("trace-1");
    }

    @Test
    void rejectsUndecodablePayload() {
        byte[] garbage = "not telemetry".getBytes(StandardCharsets.UTF_8);
        assertThrows(TelemetryDecodeException.class, () -> decoder.decode("raw.traces", garbage));
    }

    @Test
    void rejectsEmptyPayload() {
        assertThrows(TelemetryDecodeException.class, () -> decoder.decode("raw.traces", new byte[0]));
    }
}
