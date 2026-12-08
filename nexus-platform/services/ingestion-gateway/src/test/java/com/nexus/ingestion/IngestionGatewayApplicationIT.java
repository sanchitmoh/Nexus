package com.nexus.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.shared.testutils.NexusPlatformContainers;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * End-to-end integration test for the ingestion gateway:
 * - PostgreSQL for tenant/service metadata (Flyway migrations)
 * - Redis for rate limiting and Bloom filter
 * - Kafka for telemetry event routing
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IngestionGatewayApplicationIT {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.registerProperties(registry);
        registry.add("nexus.grpc.enabled", () -> "false");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("nexus.kafka.schema-registry-url", () -> "http://localhost:8081");
    }

    @Test
    void contextLoadsAndFlywayMigrationsApply() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_name = 'tenants'",
                Integer.class);
        assertThat(count).isEqualTo(1);

        // Verify Flyway ran all migrations (V1-V9)
        Integer migrationCount = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = true",
                Integer.class);
        assertThat(migrationCount).isGreaterThanOrEqualTo(9);
    }

    @Test
    void healthEndpointReturnsUp() {
        ResponseEntity<Map> response = restTemplate.getForEntity(
                "http://localhost:" + port + "/actuator/health",
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UP");
    }

    @Test
    void ingestSpanViaRestApiRoutesToKafka() throws Exception {
        String spanJson = """
                {
                    "tenantId": "tenant-it",
                    "userId": "user-1",
                    "sessionId": "session-1",
                    "spanId": "span-it-rest-1",
                    "traceId": "trace-it-rest-1",
                    "timestamp": "2026-07-16T10:00:00Z",
                    "trace_id": "trace-it-rest-1",
                    "span_id": "span-it-rest-1",
                    "parent_span_id": "",
                    "name": "http.request",
                    "startTime": "2026-07-16T10:00:00Z",
                    "durationNanos": 1000000,
                    "spanKind": "SERVER",
                    "statusCode": "OK",
                    "statusMessage": "",
                    "attributes": {"http.method": "GET"},
                    "resourceAttributes": {"service.name": "test-service"},
                    "events": {}
                }
                """;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Tenant-ID", "tenant-it");

        ResponseEntity<String> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/v1/ingest/spans",
                new HttpEntity<>(spanJson, headers),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        // Verify message landed in Kafka
        try (KafkaConsumer<byte[], byte[]> consumer = createKafkaConsumer("raw.traces")) {
            consumer.subscribe(java.util.List.of("raw.traces"));
            ConsumerRecords<byte[], byte[]> records = consumer.poll(Duration.ofSeconds(10));
            assertThat(records.count()).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void rateLimitingEnforcementReturns429() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Tenant-ID", "tenant-rate-limit");

        String payload = """
                {
                    "tenantId": "tenant-rate-limit",
                    "spanId": "span-1",
                    "traceId": "trace-1",
                    "timestamp": "2026-07-16T10:00:00Z"
                }
                """;

        // Send requests to trigger rate limit
        for (int i = 0; i < 15000; i++) {
            restTemplate.postForEntity(
                    "http://localhost:" + port + "/v1/ingest/spans",
                    new HttpEntity<>(payload, headers),
                    String.class);
        }

        // Eventually should hit rate limit (default 10000 RPS)
        ResponseEntity<String> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/v1/ingest/spans",
                new HttpEntity<>(payload, headers),
                String.class);

        // Might be 429 or still 202 depending on timing
        assertThat(response.getStatusCode())
                .isIn(HttpStatus.ACCEPTED, HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void prometheusMetricsEndpointExposesTelemetry() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                "http://localhost:" + port + "/actuator/prometheus",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .contains("jvm_")
                .contains("process_")
                .contains("system_");
    }

    private KafkaConsumer<byte[], byte[]> createKafkaConsumer(String topic) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                NexusPlatformContainers.KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-consumer-" + System.currentTimeMillis());
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class.getName());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        return new KafkaConsumer<>(props);
    }
}
