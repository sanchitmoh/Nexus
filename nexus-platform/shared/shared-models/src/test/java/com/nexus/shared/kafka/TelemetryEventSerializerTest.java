package com.nexus.shared.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.SpanTelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.StatusCode;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for the confluent × protobuf-java version contract. Serializing an
 * enum-bearing telemetry record through {@link KafkaProtobufSerializer} exercises the
 * descriptor→schema conversion that VerifyErrors under confluent 7.7.2 with protobuf-java 4.x.
 * If this fails again, the ingest path is broken at runtime — do not downgrade confluent below
 * the protobuf-4-compatible line.
 */
class TelemetryEventSerializerTest {

    @Test
    void serializesEnumBearingSpanWithoutVerifyError() {
        TelemetryEventSerializer serializer = new TelemetryEventSerializer();
        serializer.configure(
                Map.of("schema.registry.url", "mock://nexus-serializer-test", "auto.register.schemas", true),
                false);

        SpanTelemetryEvent span = new SpanTelemetryEvent(
                "tenant-a", "checkout", "prod", "evt-1", "route-1", Instant.now(),
                "trace-1", "span-1", "", "op", Instant.now(), 1_000_000L,
                null, StatusCode.OK, "", Map.of("k", "v"), Map.of("r", "s"), Map.of());

        byte[] serialized = serializer.serialize("raw.traces", span);

        assertThat(serialized).isNotNull().isNotEmpty();
    }
}
