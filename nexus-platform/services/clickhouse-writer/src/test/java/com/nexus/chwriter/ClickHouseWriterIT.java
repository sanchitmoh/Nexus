package com.nexus.chwriter;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nexus.shared.model.TelemetryEvent.SpanTelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.StatusCode;
import com.nexus.shared.testutils.NexusPlatformContainers;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * End-to-end: JSON spans produced to {@code raw.traces} are consumed and land in
 * {@code nexus.traces} — the same assertion {@code k6/contract/ingest-e2e.js} makes,
 * minus the protobuf/schema-registry hop.
 */
@SpringBootTest
class ClickHouseWriterIT {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.KAFKA.start();
        NexusPlatformContainers.CLICKHOUSE.start();
        registry.add("spring.kafka.bootstrap-servers", NexusPlatformContainers.KAFKA::getBootstrapServers);
        registry.add("spring.datasource.url", NexusPlatformContainers.CLICKHOUSE::getJdbcUrl);
        registry.add("spring.datasource.driver-class-name", () -> "com.clickhouse.jdbc.ClickHouseDriver");
        registry.add("spring.datasource.username", NexusPlatformContainers.CLICKHOUSE::getUsername);
        registry.add("spring.datasource.password", NexusPlatformContainers.CLICKHOUSE::getPassword);
        registry.add("spring.kafka.properties.schema.registry.url", () -> "http://localhost:8081");
    }

    @BeforeAll
    static void createSchema() throws Exception {
        NexusPlatformContainers.CLICKHOUSE.start();
        try (Connection connection = DriverManager.getConnection(
                NexusPlatformContainers.CLICKHOUSE.getJdbcUrl(),
                NexusPlatformContainers.CLICKHOUSE.getUsername(),
                NexusPlatformContainers.CLICKHOUSE.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS nexus");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS nexus.traces (
                        tenant_id String, trace_id String, span_id String, parent_span_id Nullable(String),
                        service_name String, operation_name String, start_time DateTime64(9), duration_ns UInt64,
                        status_code UInt8, error UInt8, sampling_decision String,
                        attributes Map(String, String), resource_attrs Map(String, String)
                    ) ENGINE = MergeTree() ORDER BY (tenant_id, service_name, start_time)
                    """);
        }
    }

    @Test
    void landsProducedSpansInClickHouse() throws Exception {
        String traceId = "trace-it-1";
        try (KafkaProducer<byte[], byte[]> producer = producer()) {
            for (int i = 0; i < 1000; i++) {
                byte[] payload = MAPPER.writeValueAsBytes(span(traceId, "span-" + i));
                producer.send(new ProducerRecord<>("raw.traces", payload));
            }
            producer.flush();
        }

        Awaitility.await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
            Long count = jdbc.queryForObject(
                    "SELECT count() FROM nexus.traces WHERE trace_id = ?", Long.class, traceId);
            assertThat(count).isGreaterThanOrEqualTo(1000L);
        });
    }

    private static KafkaProducer<byte[], byte[]> producer() {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, NexusPlatformContainers.KAFKA.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class.getName());
        return new KafkaProducer<>(props);
    }

    private static SpanTelemetryEvent span(String traceId, String spanId) {
        Instant now = Instant.parse("2026-07-05T10:00:00Z");
        return new SpanTelemetryEvent(
                "tenant-k6", "k6-ingest", "ci", spanId, traceId, now,
                traceId, spanId, "", "k6.synthetic.request", now, 1_000_000L,
                null, StatusCode.OK, "", Map.of("http_method", "GET"), Map.of("service_namespace", "k6"), Map.of());
    }
}
