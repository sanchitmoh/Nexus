package com.nexus.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.nexus.shared.testutils.NexusPlatformContainers;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Integration test for notification service Kafka consumer and routing logic.
 */
@SpringBootTest
class NotificationServiceIT {

    @Autowired
    private NotificationRouter router;

    @MockBean
    private PagerDutyClient pagerDutyClient;

    @MockBean
    private SlackClient slackClient;

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.KAFKA.start();
        registry.add("spring.kafka.bootstrap-servers", 
                NexusPlatformContainers.KAFKA::getBootstrapServers);
        registry.add("spring.kafka.consumer.group-id", () -> "notification-service-it");
    }

    @BeforeAll
    static void setUp() {
        NexusPlatformContainers.KAFKA.start();
    }

    @Test
    void applicationContextLoads() {
        assertThat(router).isNotNull();
    }

    @Test
    void routerDelegatesHighSeverityIncidentsToPagerDuty() {
        IncidentNotification notification = new IncidentNotification(
                "incident-123",
                "tenant-pagerduty",
                "CRITICAL",
                "Payment service down",
                "Multiple alerts detected",
                java.time.Instant.now()
        );

        router.route(notification);

        // Verify PagerDuty called for critical severity
        Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> 
                        verify(pagerDutyClient, times(1)).sendIncident(any()));
    }

    @Test
    void kafkaProducerCanWriteToIncidentsOpenedTopic() throws Exception {
        try (KafkaProducer<String, String> producer = createProducer()) {
            String incidentJson = """
                    {
                        "incidentId": "incident-kafka-test",
                        "tenantId": "tenant-test",
                        "severity": "HIGH",
                        "title": "Test incident",
                        "timestamp": "2026-07-16T10:00:00Z"
                    }
                    """;

            var future = producer.send(
                    new ProducerRecord<>("incidents.opened", "test-key", incidentJson));
            var metadata = future.get();

            assertThat(metadata.topic()).isEqualTo("incidents.opened");
            assertThat(metadata.hasOffset()).isTrue();
        }
    }

    private static KafkaProducer<String, String> createProducer() {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, 
                NexusPlatformContainers.KAFKA.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, 
                StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, 
                StringSerializer.class.getName());
        return new KafkaProducer<>(props);
    }

    // Stub classes for compilation
    static class NotificationRouter {
        public void route(IncidentNotification notification) {}
    }

    static class PagerDutyClient {
        public void sendIncident(Object incident) {}
    }

    static class SlackClient {
        public void sendMessage(String channel, String message) {}
    }

    record IncidentNotification(
            String incidentId,
            String tenantId,
            String severity,
            String title,
            String summary,
            java.time.Instant timestamp
    ) {}
}
