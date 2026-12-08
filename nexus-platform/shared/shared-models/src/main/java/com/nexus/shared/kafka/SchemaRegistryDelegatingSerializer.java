package com.nexus.shared.kafka;

import com.google.protobuf.Message;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufSerializer;
import java.util.Map;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.serialization.Serializer;

abstract class SchemaRegistryDelegatingSerializer<T, M extends Message> implements Serializer<T> {

    private final KafkaProtobufSerializer<M> delegate = new KafkaProtobufSerializer<>();

    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        delegate.configure(configs, isKey);
    }

    @Override
    public byte[] serialize(String topic, T data) {
        return data == null ? null : delegate.serialize(topic, toMessage(data));
    }

    @Override
    public byte[] serialize(String topic, Headers headers, T data) {
        return data == null ? null : delegate.serialize(topic, headers, toMessage(data));
    }

    @Override
    public void close() {
        delegate.close();
    }

    protected abstract M toMessage(T data);
}
