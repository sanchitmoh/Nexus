package com.nexus.stream.kafka;

import com.nexus.stream.config.StreamProcessorConfig;
import org.apache.flink.api.common.eventtime.WatermarkStrategy;
import org.apache.flink.api.common.serialization.SerializationSchema;
import org.apache.flink.connector.base.DeliveryGuarantee;
import org.apache.flink.connector.kafka.sink.KafkaRecordSerializationSchema;
import org.apache.flink.connector.kafka.sink.KafkaSink;
import org.apache.flink.connector.kafka.source.KafkaSource;
import org.apache.flink.connector.kafka.source.enumerator.initializer.OffsetsInitializer;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;

public final class NexusKafka {

    private NexusKafka() {
    }

    public static DataStream<RawTelemetryRecord> source(
            StreamExecutionEnvironment environment,
            StreamProcessorConfig config,
            String topic,
            String groupId
    ) {
        KafkaSource<RawTelemetryRecord> source = KafkaSource.<RawTelemetryRecord>builder()
                .setBootstrapServers(config.bootstrapServers())
                .setTopics(topic)
                .setGroupId(groupId)
                .setStartingOffsets(OffsetsInitializer.committedOffsets(OffsetResetStrategy.EARLIEST))
                .setDeserializer(new NexusTelemetryDeserializationSchema(config.schemaRegistryUrl()))
                .build();

        return environment.fromSource(source, WatermarkStrategy.noWatermarks(), topic + "-source");
    }

    public static <T> KafkaSink<T> exactlyOnceSink(
            StreamProcessorConfig config,
            String topic,
            SerializationSchema<T> valueSchema,
            String transactionalIdPrefix
    ) {
        return KafkaSink.<T>builder()
                .setBootstrapServers(config.bootstrapServers())
                .setRecordSerializer(KafkaRecordSerializationSchema.<T>builder()
                        .setTopic(topic)
                        .setValueSerializationSchema(valueSchema)
                        .build())
                .setDeliveryGuarantee(DeliveryGuarantee.EXACTLY_ONCE)
                .setTransactionalIdPrefix(transactionalIdPrefix)
                .build();
    }
}
