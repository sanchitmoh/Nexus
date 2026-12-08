package com.nexus.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Pact provider verification test for Kafka message contracts.
 */
@Provider("kafka")
@PactFolder("../../pacts")
public class KafkaProviderTest {

    private static final DateTimeFormatter ISO_UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setup(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("trace event published to raw.traces topic")
    public MessageAndMetadata provideTraceEvent() throws Exception {
        Map<String, Object> event = new HashMap<>();
        event.put("event_id", UUID.randomUUID().toString());
        event.put("tenant_id", "tenant-123");
        event.put("ingested_at", ISO_UTC.format(Instant.now()));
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
        payload.put("resource", Map.of(
                "service.name", "api-gateway",
                "service.version", "1.2.3",
                "deployment.environment", "production"
        ));
        payload.put("attributes", Map.of(
                "http.method", "GET",
                "http.url", "/api/users",
                "http.status_code", 200,
                "http.user_agent", "Mozilla/5.0"
        ));
        event.put("payload", payload);

        return new MessageAndMetadata(
                objectMapper.writeValueAsBytes(event),
                Map.of("kafka_topic", "raw.traces", "kafka_key", "tenant-123", "content-type", "application/json")
        );
    }

    @PactVerifyProvider("metric event published to raw.metrics topic")
    public MessageAndMetadata provideMetricEvent() throws Exception {
        Map<String, Object> event = new HashMap<>();
        event.put("event_id", UUID.randomUUID().toString());
        event.put("tenant_id", "tenant-123");
        event.put("ingested_at", ISO_UTC.format(Instant.now()));
        event.put("signal_type", "metric");

        Map<String, Object> payload = new HashMap<>();
        payload.put("metric_name", "http.request.duration");
        payload.put("metric_type", "HISTOGRAM");
        payload.put("unit", "ms");
        payload.put("timestamp_unix_nano", 1721558400000000000L);
        payload.put("value", 125.5);
        payload.put("resource", Map.of(
                "service.name", "api-gateway",
                "service.version", "1.2.3"
        ));
        payload.put("labels", Map.of(
                "http.method", "GET",
                "http.route", "/api/users",
                "http.status_code", "200"
        ));
        event.put("payload", payload);

        return new MessageAndMetadata(
                objectMapper.writeValueAsBytes(event),
                Map.of("kafka_topic", "raw.metrics", "kafka_key", "tenant-123", "content-type", "application/json")
        );
    }

    @PactVerifyProvider("log event published to raw.logs topic")
    public MessageAndMetadata provideLogEvent() throws Exception {
        Map<String, Object> event = new HashMap<>();
        event.put("event_id", UUID.randomUUID().toString());
        event.put("tenant_id", "tenant-123");
        event.put("ingested_at", ISO_UTC.format(Instant.now()));
        event.put("signal_type", "log");

        Map<String, Object> payload = new HashMap<>();
        payload.put("timestamp_unix_nano", 1721558400000000000L);
        payload.put("severity_text", "ERROR");
        payload.put("severity_number", 17);
        payload.put("body", "Connection timeout to database");
        payload.put("trace_id", "5B8EFFF798038103D269B633813FC60C");
        payload.put("span_id", "EEE19B7EC3C1B174");
        payload.put("resource", Map.of(
                "service.name", "order-service",
                "service.version", "2.1.0"
        ));
        payload.put("attributes", Map.of(
                "db.system", "postgresql",
                "db.name", "orders",
                "db.connection_timeout_ms", 5000
        ));
        event.put("payload", payload);

        return new MessageAndMetadata(
                objectMapper.writeValueAsBytes(event),
                Map.of("kafka_topic", "raw.logs", "kafka_key", "tenant-123", "content-type", "application/json")
        );
    }
}
