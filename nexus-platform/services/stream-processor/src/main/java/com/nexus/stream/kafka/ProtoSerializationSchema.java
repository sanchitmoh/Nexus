package com.nexus.stream.kafka;

import com.nexus.shared.kafka.AnomalyScoredEventSerializer;
import com.nexus.shared.kafka.DlqEnvelopeSerializer;
import com.nexus.shared.kafka.TelemetryEventSerializer;
import java.io.Serial;
import java.util.Map;
import org.apache.flink.api.common.serialization.SerializationSchema;
import org.apache.kafka.common.serialization.Serializer;

public final class ProtoSerializationSchema<T> implements SerializationSchema<T> {

    @Serial
    private static final long serialVersionUID = 1L;

    public enum Kind {
        TELEMETRY,
        DLQ,
        ANOMALY
    }

    private final String topic;
    private final String schemaRegistryUrl;
    private final Kind kind;
    private transient Serializer<T> serializer;

    public ProtoSerializationSchema(String topic, String schemaRegistryUrl, Kind kind) {
        this.topic = topic;
        this.schemaRegistryUrl = schemaRegistryUrl;
        this.kind = kind;
    }

    @Override
    public void open(InitializationContext context) {
        serializer = createSerializer();
        serializer.configure(Map.of("schema.registry.url", schemaRegistryUrl), false);
    }

    @Override
    public byte[] serialize(T element) {
        return serializer.serialize(topic, element);
    }

    @SuppressWarnings("unchecked")
    private Serializer<T> createSerializer() {
        return switch (kind) {
            case TELEMETRY -> (Serializer<T>) new TelemetryEventSerializer();
            case DLQ -> (Serializer<T>) new DlqEnvelopeSerializer();
            case ANOMALY -> (Serializer<T>) new AnomalyScoredEventSerializer();
        };
    }
}
