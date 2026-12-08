package com.nexus.ingestion.config;

import com.nexus.shared.kafka.DlqEnvelopeSerializer;
import com.nexus.shared.kafka.TelemetryEventSerializer;
import com.nexus.shared.kafka.TenantRoutingKeySerializer;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TenantRoutingKey;
import io.confluent.kafka.serializers.AbstractKafkaSchemaSerDeConfig;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufSerializerConfig;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.JedisPooled;

@Configuration
public class IngestionGatewayConfig {

    @Bean
    public JedisPooled jedisPooled(NexusIngestionProperties properties) {
        NexusIngestionProperties.Redis redis = properties.getRedis();

        DefaultJedisClientConfig clientConfig = DefaultJedisClientConfig.builder()
                .user(redis.getUsername().isBlank() ? null : redis.getUsername())
                .password(redis.getPassword().isBlank() ? null : redis.getPassword())
                .ssl(redis.isSsl())
                .timeoutMillis((int) redis.getTimeout().toMillis())
                .build();

        return new JedisPooled(new HostAndPort(redis.getHost(), redis.getPort()), clientConfig);
    }

    @Bean
    public ProducerFactory<TenantRoutingKey, TelemetryEvent> telemetryProducerFactory(
            NexusIngestionProperties properties,
            Environment environment
    ) {
        return new DefaultKafkaProducerFactory<>(
                baseProducerConfig(properties, environment),
                new TenantRoutingKeySerializer(),
                new TelemetryEventSerializer()
        );
    }

    @Bean
    public KafkaTemplate<TenantRoutingKey, TelemetryEvent> telemetryKafkaTemplate(
            ProducerFactory<TenantRoutingKey, TelemetryEvent> telemetryProducerFactory
    ) {
        return new KafkaTemplate<>(telemetryProducerFactory);
    }

    @Bean
    public ProducerFactory<TenantRoutingKey, DlqEnvelope> dlqProducerFactory(
            NexusIngestionProperties properties,
            Environment environment
    ) {
        return new DefaultKafkaProducerFactory<>(
                baseProducerConfig(properties, environment),
                new TenantRoutingKeySerializer(),
                new DlqEnvelopeSerializer()
        );
    }

    @Bean
    public KafkaTemplate<TenantRoutingKey, DlqEnvelope> dlqKafkaTemplate(
            ProducerFactory<TenantRoutingKey, DlqEnvelope> dlqProducerFactory
    ) {
        return new KafkaTemplate<>(dlqProducerFactory);
    }

    private Map<String, Object> baseProducerConfig(NexusIngestionProperties properties, Environment environment) {
        Map<String, Object> config = new HashMap<>();
        config.put(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                environment.getProperty("spring.kafka.bootstrap-servers", "localhost:9092")
        );
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        config.put(ProducerConfig.RETRIES_CONFIG, 5);
        config.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "zstd");
        config.put(ProducerConfig.LINGER_MS_CONFIG, 10);
        config.put(ProducerConfig.BATCH_SIZE_CONFIG, 65_536);
        config.put(AbstractKafkaSchemaSerDeConfig.SCHEMA_REGISTRY_URL_CONFIG, properties.getKafka().getSchemaRegistryUrl());
        config.put(KafkaProtobufSerializerConfig.AUTO_REGISTER_SCHEMAS, properties.getKafka().isAutoRegisterSchemas());
        return config;
    }
}
