package com.nexus.chwriter.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nexus.proto.ingestion.v1.TelemetryRecord;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.proto.TelemetryProtoMapper;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.common.errors.SerializationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Decodes a raw Kafka payload into a {@link TelemetryEvent}. Protobuf-via-Schema-Registry
 * first, JSON as a fallback — the same dual strategy the Flink source uses. Throws when the
 * payload decodes as neither, so the caller can route the bytes to the DLQ with fidelity.
 */
@Component
public class TelemetryDecoder {

    private final String schemaRegistryUrl;
    private final TelemetryProtoMapper protoMapper = new TelemetryProtoMapper();
    private final ObjectMapper jsonMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private KafkaProtobufDeserializer<TelemetryRecord> protobufDeserializer;

    public TelemetryDecoder(
            @Value("${spring.kafka.properties.schema.registry.url:http://localhost:8081}") String schemaRegistryUrl) {
        this.schemaRegistryUrl = schemaRegistryUrl;
    }

    @PostConstruct
    void init() {
        protobufDeserializer = new KafkaProtobufDeserializer<>();
        Map<String, Object> config = new HashMap<>();
        config.put("schema.registry.url", schemaRegistryUrl);
        config.put("specific.protobuf.value.type", TelemetryRecord.class.getName());
        protobufDeserializer.configure(config, false);
    }

    public TelemetryEvent decode(String topic, byte[] payload) {
        if (payload == null || payload.length == 0) {
            throw new TelemetryDecodeException("empty telemetry payload");
        }
        try {
            return protoMapper.toDomain(protobufDeserializer.deserialize(topic, payload));
        } catch (SerializationException protobufFailure) {
            return decodeJson(payload, protobufFailure);
        }
    }

    private TelemetryEvent decodeJson(byte[] payload, SerializationException protobufFailure) {
        try {
            String json = new String(payload, StandardCharsets.UTF_8);
            return jsonMapper.readValue(json, TelemetryEvent.class);
        } catch (Exception jsonFailure) {
            throw new TelemetryDecodeException(
                    "protobuf/json telemetry decode failed: " + protobufFailure.getMessage()
                            + " | " + jsonFailure.getMessage(), jsonFailure);
        }
    }
}
