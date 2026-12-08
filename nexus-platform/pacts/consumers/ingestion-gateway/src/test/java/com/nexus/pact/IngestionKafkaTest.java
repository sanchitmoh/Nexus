package com.nexus.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pact consumer test for Ingestion Gateway -> Kafka contract.
 * 
 * This test defines the expected message format that Ingestion Gateway
 * will publish to Kafka topics.
 */
@ExtendWith(PactConsumerTestExt.class)
public class IngestionKafkaTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Contract: Ingestion Gateway publishes trace/span events to raw.traces topic
     */
    @Pact(consumer = "ingestion-gateway", provider = "kafka")
    public V4Pact traceEventPublishContract(MessagePactBuilder builder) {
        return builder
            .expectsToReceive("trace event published to raw.traces topic")
            .withMetadata(Map.of(
                "kafka_topic", "raw.traces",
                "kafka_key", "tenant-123",
                "content-type", "application/json"
            ))
            .withContent(new PactDslJsonBody()
                .uuid("event_id")
                .stringValue("tenant_id", "tenant-123")
                .datetime("ingested_at", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-21T10:30:00Z"))
                .stringValue("signal_type", "trace")
                .stringValue("sampling_decision", "RECORD_AND_SAMPLE")
                .object("payload")
                    .stringType("trace_id", "5B8EFFF798038103D269B633813FC60C")
                    .stringType("span_id", "EEE19B7EC3C1B174")
                    .stringType("parent_span_id", "5B8EFFF798038103")
                    .stringType("name", "GET /api/users")
                    .stringType("kind", "SERVER")
                    .numberType("start_time_unix_nano", 1721558400000000000L)
                    .numberType("end_time_unix_nano", 1721558400150000000L)
                    .numberType("duration_ns", 150000000)
                    .object("resource")
                        .stringType("service.name", "api-gateway")
                        .stringType("service.version", "1.2.3")
                        .stringType("deployment.environment", "production")
                    .closeObject()
                    .object("attributes")
                        .stringType("http.method", "GET")
                        .stringType("http.url", "/api/users")
                        .numberType("http.status_code", 200)
                        .stringType("http.user_agent", "Mozilla/5.0")
                    .closeObject()
                .closeObject()
            )
            .toPact(V4Pact.class);
    }

    /**
     * Contract: Ingestion Gateway publishes metric events to raw.metrics topic
     */
    @Pact(consumer = "ingestion-gateway", provider = "kafka")
    public V4Pact metricEventPublishContract(MessagePactBuilder builder) {
        return builder
            .expectsToReceive("metric event published to raw.metrics topic")
            .withMetadata(Map.of(
                "kafka_topic", "raw.metrics",
                "kafka_key", "tenant-123",
                "content-type", "application/json"
            ))
            .withContent(new PactDslJsonBody()
                .uuid("event_id")
                .stringValue("tenant_id", "tenant-123")
                .datetime("ingested_at", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-21T10:30:00Z"))
                .stringValue("signal_type", "metric")
                .object("payload")
                    .stringType("metric_name", "http.request.duration")
                    .stringType("metric_type", "HISTOGRAM")
                    .stringType("unit", "ms")
                    .numberType("timestamp_unix_nano", 1721558400000000000L)
                    .numberType("value", 125.5)
                    .object("resource")
                        .stringType("service.name", "api-gateway")
                        .stringType("service.version", "1.2.3")
                    .closeObject()
                    .object("labels")
                        .stringType("http.method", "GET")
                        .stringType("http.route", "/api/users")
                        .stringType("http.status_code", "200")
                    .closeObject()
                .closeObject()
            )
            .toPact(V4Pact.class);
    }

    /**
     * Contract: Ingestion Gateway publishes log events to raw.logs topic
     */
    @Pact(consumer = "ingestion-gateway", provider = "kafka")
    public V4Pact logEventPublishContract(MessagePactBuilder builder) {
        return builder
            .expectsToReceive("log event published to raw.logs topic")
            .withMetadata(Map.of(
                "kafka_topic", "raw.logs",
                "kafka_key", "tenant-123",
                "content-type", "application/json"
            ))
            .withContent(new PactDslJsonBody()
                .uuid("event_id")
                .stringValue("tenant_id", "tenant-123")
                .datetime("ingested_at", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-21T10:30:00Z"))
                .stringValue("signal_type", "log")
                .object("payload")
                    .numberType("timestamp_unix_nano", 1721558400000000000L)
                    .stringType("severity_text", "ERROR")
                    .numberType("severity_number", 17)
                    .stringType("body", "Connection timeout to database")
                    .stringType("trace_id", "5B8EFFF798038103D269B633813FC60C")
                    .stringType("span_id", "EEE19B7EC3C1B174")
                    .object("resource")
                        .stringType("service.name", "order-service")
                        .stringType("service.version", "2.1.0")
                    .closeObject()
                    .object("attributes")
                        .stringType("db.system", "postgresql")
                        .stringType("db.name", "orders")
                        .numberType("db.connection_timeout_ms", 5000)
                    .closeObject()
                .closeObject()
            )
            .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "traceEventPublishContract", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
    void testTraceEventPublish(V4Pact pact) throws Exception {
        // Extract the message from the pact
        V4Interaction.AsynchronousMessage message = pact.getInteractions().get(0).asAsynchronousMessage();
        byte[] messageBody = message.getContents().getContents().getValue();
        
        // Parse the JSON message
        Map<String, Object> event = objectMapper.readValue(messageBody, Map.class);
        
        // Assert message structure matches contract
        assertThat(event).isNotNull();
        assertThat(event).containsKey("event_id");
        assertThat(event.get("tenant_id")).isEqualTo("tenant-123");
        assertThat(event.get("signal_type")).isEqualTo("trace");
        
        // Assert payload structure
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) event.get("payload");
        assertThat(payload).containsKey("trace_id");
        assertThat(payload).containsKey("span_id");
        assertThat(payload).containsKey("name");
        assertThat(payload).containsKey("duration_ns");
        
        // Assert metadata
        Map<String, Object> metadata = message.getMetadata();
        assertThat(metadata.get("kafka_topic")).isEqualTo("raw.traces");
        assertThat(metadata.get("kafka_key")).isEqualTo("tenant-123");
    }

    @Test
    @PactTestFor(pactMethod = "metricEventPublishContract", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
    void testMetricEventPublish(V4Pact pact) throws Exception {
        // Extract the message from the pact
        V4Interaction.AsynchronousMessage message = pact.getInteractions().get(0).asAsynchronousMessage();
        byte[] messageBody = message.getContents().getContents().getValue();
        
        // Parse the JSON message
        Map<String, Object> event = objectMapper.readValue(messageBody, Map.class);
        
        // Assert message structure
        assertThat(event).isNotNull();
        assertThat(event.get("tenant_id")).isEqualTo("tenant-123");
        assertThat(event.get("signal_type")).isEqualTo("metric");
        
        // Assert payload structure
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) event.get("payload");
        assertThat(payload).containsKey("metric_name");
        assertThat(payload).containsKey("metric_type");
        assertThat(payload).containsKey("value");
        assertThat(payload.get("metric_name")).isEqualTo("http.request.duration");
        
        // Assert metadata
        Map<String, Object> metadata = message.getMetadata();
        assertThat(metadata.get("kafka_topic")).isEqualTo("raw.metrics");
    }

    @Test
    @PactTestFor(pactMethod = "logEventPublishContract", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
    void testLogEventPublish(V4Pact pact) throws Exception {
        // Extract the message from the pact
        V4Interaction.AsynchronousMessage message = pact.getInteractions().get(0).asAsynchronousMessage();
        byte[] messageBody = message.getContents().getContents().getValue();
        
        // Parse the JSON message
        Map<String, Object> event = objectMapper.readValue(messageBody, Map.class);
        
        // Assert message structure
        assertThat(event).isNotNull();
        assertThat(event.get("signal_type")).isEqualTo("log");
        
        // Assert payload structure
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) event.get("payload");
        assertThat(payload).containsKey("severity_text");
        assertThat(payload).containsKey("body");
        assertThat(payload.get("severity_text")).isEqualTo("ERROR");
        
        // Assert metadata
        Map<String, Object> metadata = message.getMetadata();
        assertThat(metadata.get("kafka_topic")).isEqualTo("raw.logs");
    }
}
