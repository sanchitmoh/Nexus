package com.nexus.alert.kafka;

import com.nexus.proto.ingestion.v1.AnomalyScoredRecord;
import com.nexus.shared.model.AnomalyScoredEvent;
import com.nexus.shared.proto.TelemetryProtoMapper;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.serialization.Deserializer;

public final class AnomalyScoredEventDeserializer implements Deserializer<AnomalyScoredEvent> {

    private final KafkaProtobufDeserializer<AnomalyScoredRecord> delegate = new KafkaProtobufDeserializer<>();
    private final TelemetryProtoMapper mapper = new TelemetryProtoMapper();

    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        Map<String, Object> delegateConfig = new HashMap<>(configs);
        delegateConfig.put("specific.protobuf.value.type", AnomalyScoredRecord.class.getName());
        delegate.configure(delegateConfig, isKey);
    }

    @Override
    public AnomalyScoredEvent deserialize(String topic, byte[] data) {
        if (data == null) {
            return null;
        }
        return mapper.toDomain(delegate.deserialize(topic, data));
    }

    @Override
    public AnomalyScoredEvent deserialize(String topic, Headers headers, byte[] data) {
        if (data == null) {
            return null;
        }
        return mapper.toDomain(delegate.deserialize(topic, headers, data));
    }

    @Override
    public void close() {
        delegate.close();
    }
}
