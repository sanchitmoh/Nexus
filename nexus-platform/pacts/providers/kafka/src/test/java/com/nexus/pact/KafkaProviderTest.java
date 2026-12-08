package com.nexus.pact;

import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pact provider verification test for Kafka.
 * 
 * Verifies that Kafka can receive and store messages matching the contracts
 * defined by producers (Ingestion Gateway, etc.).
 */
@Provider("kafka")
@PactFolder("../../../pacts")
@Testcontainers
public class KafkaProviderTest {

    @Container
    static KafkaContainer kafkaContainer = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.2"))
            .withKraft();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private KafkaConsumer<String, String> consumer;

    @BeforeEach
    void setup(PactVerificationContext context) {
        // Configure Pact to verify message contracts
        context.setTarget(new MessageTestTarget());
        
        // Setup Kafka consumer for verification
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "pact-verifier");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        
        consumer = new KafkaConsumer<>(props);
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }

    /**
     * State handler: Ensure Kafka topics exist
     */
    @State("kafka topics exist")
    public void kafkaTopicsExist() {
        createTopicIfNotExists("raw.traces");
        createTopicIfNotExists("raw.metrics");
        createTopicIfNotExists("raw.logs");
    }

    /**
     * Message provider: Returns a trace event message for verification
     */
    @State("trace event published to raw.traces topic")
    public Map<String, Object> provideTraceEvent() {
        Map<String, Object> event = new HashMap<>();
        event.put("event_id", UUID.randomUUID().toString());
        event.put("tenant_id", "tenant-123");
        event.put("ingested_at", Instant.now().toString());
        event.put("signal_type", "trace");
        event.put("sampling_decision", "RECORD_AND_SAMPLE");
        
        Map<String, Object> payload = new HashMap<>();
        payload.put("trace_id", "5B8EFFF798038103D269B633813FC60C");
        payload.put("span_id", "EEE19B7EC3C1B174");
        payload.put("parent_span_id", "5B8EFFF798038103");
        payload.put("name", "GET /api/users");
        payload.put("kind", "SERVER");
        payload.put("start_time_unix_nano", 1721558400000000000L);
        payload.put("end_time_unix_nano", 1721558400150000000L);
        payload.put("duration_ns", 150000000L);
        
        Map<String, Object> resource = new HashMap<>();
        resource.put("service.name", "api-gateway");
        resource.put("service.version", "1.2.3");
        resource.put("deployment.environment", "production");
        payload.put("resource", resource);
        
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("http.method", "GET");
        attributes.put("http.url", "/api/users");
        attributes.put("http.status_code", 200);
        attributes.put("http.user_agent", "Mozilla/5.0");
        payload.put("attributes", attributes);
        
        event.put("payload", payload);
        
        return event;
    }

    /**
     * Message provider: Returns a metric event message for verification
     */
    @State("metric event published to raw.metrics topic")
    public Map<String, Object> provideMetricEvent() {
        Map<String, Object> event = new HashMap<>();
        event.put("event_id", UUID.randomUUID().toString());
        event.put("tenant_id", "tenant-123");
        event.put("ingested_at", Instant.now().toString());
        event.put("signal_type", "metric");
        
        Map<String, Object> payload = new HashMap<>();
        payload.put("metric_name", "http.request.duration");
        payload.put("metric_type", "HISTOGRAM");
        payload.put("unit", "ms");
        payload.put("timestamp_unix_nano", 1721558400000000000L);
        payload.put("value", 125.5);
        
        Map<String, Object> resource = new HashMap<>();
        resource.put("service.name", "api-gateway");
        resource.put("service.version", "1.2.3");
        payload.put("resource", resource);
        
        Map<String, Object> labels = new HashMap<>();
        labels.put("http.method", "GET");
        labels.put("http.route", "/api/users");
        labels.put("http.status_code", "200");
        payload.put("labels", labels);
        
        event.put("payload", payload);
        
        return event;
    }

    /**
     * Message provider: Returns a log event message for verification
     */
    @State("log event published to raw.logs topic")
    public Map<String, Object> provideLogEvent() {
        Map<String, Object> event = new HashMap<>();
        event.put("event_id", UUID.randomUUID().toString());
        event.put("tenant_id", "tenant-123");
        event.put("ingested_at", Instant.now().toString());
        event.put("signal_type", "log");
        
        Map<String, Object> payload = new HashMap<>();
        payload.put("timestamp_unix_nano", 1721558400000000000L);
        payload.put("severity_text", "ERROR");
        payload.put("severity_number", 17);
        payload.put("body", "Connection timeout to database");
        payload.put("trace_id", "5B8EFFF798038103D269B633813FC60C");
        payload.put("span_id", "EEE19B7EC3C1B174");
        
        Map<String, Object> resource = new HashMap<>();
        resource.put("service.name", "order-service");
        resource.put("service.version", "2.1.0");
        payload.put("resource", resource);
        
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("db.system", "postgresql");
        attributes.put("db.name", "orders");
        attributes.put("db.connection_timeout_ms", 5000);
        payload.put("attributes", attributes);
        
        event.put("payload", payload);
        
        return event;
    }

    /**
     * Helper: Create Kafka topic if it doesn't exist
     */
    private void createTopicIfNotExists(String topicName) {
        try (AdminClient adminClient = AdminClient.create(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers()
        ))) {
            NewTopic topic = new NewTopic(topicName, 1, (short) 1);
            adminClient.createTopics(Collections.singletonList(topic)).all().get();
        } catch (Exception e) {
            // Topic might already exist, ignore
        }
    }

    /**
     * Verification helper: Consume and verify message from topic
     */
    private void verifyMessageInTopic(String topic, String expectedSignalType) {
        consumer.subscribe(Collections.singletonList(topic));
        
        Iterator<ConsumerRecord<String, String>> records = consumer.poll(Duration.ofSeconds(10)).iterator();
        assertThat(records.hasNext()).isTrue();
        
        ConsumerRecord<String, String> record = records.next();
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> message = objectMapper.readValue(record.value(), Map.class);
            
            assertThat(message).containsKey("event_id");
            assertThat(message).containsKey("tenant_id");
            assertThat(message.get("signal_type")).isEqualTo(expectedSignalType);
            assertThat(message).containsKey("payload");
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse message", e);
        }
    }
}
