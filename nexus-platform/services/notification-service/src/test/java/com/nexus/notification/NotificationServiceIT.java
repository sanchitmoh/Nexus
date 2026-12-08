package com.nexus.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.nexus.notify.IncidentConsumer;
import com.nexus.notify.IncidentNotification;
import com.nexus.notify.NotificationServiceApplication;
import com.nexus.shared.testutils.NexusPlatformContainers;
import java.time.Duration;
import java.util.Properties;
import java.util.function.Consumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Integration test for notification service Kafka consumer and deduplication logic.
 */
@SpringBootTest(classes = NotificationServiceApplication.class)
class NotificationServiceIT {

    @Autowired
    private IncidentConsumer incidentConsumer;

    @MockitoBean
    private Consumer<IncidentNotification> notificationSink;

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.KAFKA.start();
        registry.add("spring.kafka.bootstrap-servers", NexusPlatformContainers.KAFKA::getBootstrapServers);
    }

    @Test
    void applicationContextLoads() {
        assertThat(incidentConsumer).isNotNull();
    }

    @Test
    void kafkaIncidentEventIsConsumedAndDeduplicated() throws Exception {
        String incidentId = "incident-it-" + System.currentTimeMillis();
        String incidentJson = """
                {
                    "incidentId": "%s",
                    "tenantId": "tenant-it",
                    "primaryService": "checkout-service",
                    "maxScore": 0.95,
                    "reason": "Error spike detected"
                }
                """.formatted(incidentId);

        try (KafkaProducer<String, String> producer = createProducer()) {
            producer.send(new ProducerRecord<>("incident.events", "tenant-it", incidentJson)).get();
            producer.send(new ProducerRecord<>("incident.events", "tenant-it", incidentJson)).get();
            producer.flush();
        }

        Awaitility.await()
                .atMost(Duration.ofSeconds(15))
                .untilAsserted(() -> verify(notificationSink, times(1)).accept(
                        argThat(n -> incidentId.equals(n.incidentId())
                                && "checkout-service".equals(n.primaryService()))));
    }

    private static KafkaProducer<String, String> createProducer() {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, NexusPlatformContainers.KAFKA.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        return new KafkaProducer<>(props);
    }
}
