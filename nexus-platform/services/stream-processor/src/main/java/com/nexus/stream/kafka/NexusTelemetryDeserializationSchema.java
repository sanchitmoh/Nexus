package com.nexus.stream.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nexus.proto.ingestion.v1.TelemetryRecord;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.proto.TelemetryProtoMapper;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer;
import java.io.IOException;
import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.apache.flink.api.common.serialization.DeserializationSchema;
import org.apache.flink.api.common.typeinfo.TypeInformation;
import org.apache.flink.connector.kafka.source.reader.deserializer.KafkaRecordDeserializationSchema;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.flink.util.Collector;

public final class NexusTelemetryDeserializationSchema implements KafkaRecordDeserializationSchema<RawTelemetryRecord> {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String schemaRegistryUrl;
    private transient KafkaProtobufDeserializer<TelemetryRecord> protobufDeserializer;
    private transient TelemetryProtoMapper protoMapper;
    private transient ObjectMapper jsonMapper;

    public NexusTelemetryDeserializationSchema(String schemaRegistryUrl) {
        this.schemaRegistryUrl = schemaRegistryUrl;
    }

    @Override
    public void open(DeserializationSchema.InitializationContext context) {
        protobufDeserializer = new KafkaProtobufDeserializer<>();
        Map<String, Object> config = new HashMap<>();
        config.put("schema.registry.url", schemaRegistryUrl);
        config.put("specific.protobuf.value.type", TelemetryRecord.class.getName());
        protobufDeserializer.configure(config, false);
        protoMapper = new TelemetryProtoMapper();
        jsonMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Override
    public void deserialize(ConsumerRecord<byte[], byte[]> record, Collector<RawTelemetryRecord> out) throws IOException {
        byte[] payload = record.value();
        if (payload == null || payload.length == 0) {
            out.collect(RawTelemetryRecord.malformed(record.topic(), record.partition(), record.offset(), payload, "empty telemetry payload"));
            return;
        }

        try {
            TelemetryRecord message = protobufDeserializer.deserialize(record.topic(), record.headers(), payload);
            out.collect(RawTelemetryRecord.valid(record.topic(), record.partition(), record.offset(), protoMapper.toDomain(message), payload));
            return;
        } catch (SerializationException protobufFailure) {
            parseJsonFallback(record, payload, protobufFailure, out);
        }
    }

    @Override
    public TypeInformation<RawTelemetryRecord> getProducedType() {
        return TypeInformation.of(RawTelemetryRecord.class);
    }

    private void parseJsonFallback(
            ConsumerRecord<byte[], byte[]> record,
            byte[] payload,
            SerializationException protobufFailure,
            Collector<RawTelemetryRecord> out
    ) throws IOException {
        try {
            String json = new String(payload, StandardCharsets.UTF_8);
            TelemetryEvent event = jsonMapper.readValue(json, TelemetryEvent.class);
            out.collect(RawTelemetryRecord.valid(record.topic(), record.partition(), record.offset(), event, payload));
        } catch (IOException jsonFailure) {
            String message = "protobuf/json telemetry decode failed: " + protobufFailure.getMessage()
                    + " | " + jsonFailure.getMessage();
            out.collect(RawTelemetryRecord.malformed(record.topic(), record.partition(), record.offset(), payload, message));
        }
    }
}
