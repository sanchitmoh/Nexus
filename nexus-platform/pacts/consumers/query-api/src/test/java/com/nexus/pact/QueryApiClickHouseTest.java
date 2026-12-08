package com.nexus.pact;

import au.com.dius.pact.consumer.dsl.PactDslJsonArray;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pact consumer test for Query API -> ClickHouse contract.
 * 
 * This test defines the expected behavior of ClickHouse (provider) from the
 * perspective of the Query API (consumer).
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "clickhouse", pactVersion = PactSpecVersion.V3)
public class QueryApiClickHouseTest {

    /**
     * Contract: Query API expects to retrieve recent events for a given tenant from ClickHouse
     */
    @Pact(consumer = "query-api")
    public RequestResponsePact eventsQueryContract(PactDslWithProvider builder) {
        return builder
            .given("events exist for tenant-123")
            .uponReceiving("a request for recent events")
            .path("/api/v1/events")
            .method("GET")
            .query("tenant_id=tenant-123&limit=10&start_time=2026-07-20T00:00:00Z")
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonArray()
                .minArrayLike(1, 2)
                    .uuid("event_id")
                    .stringValue("tenant_id", "tenant-123")
                    .datetime("event_time", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-21T10:30:00Z"))
                    .stringType("event_type", "span.received")
                    .object("metadata")
                        .stringType("service_name", "test-service")
                        .numberType("duration_ms", 150)
                        .stringType("trace_id", "5B8EFFF798038103D269B633813FC60C")
                    .closeObject()
                .closeObject()
                .closeArray()
            )
            .toPact();
    }

    /**
     * Contract: Query API expects to retrieve metrics aggregated by hour
     */
    @Pact(consumer = "query-api")
    public RequestResponsePact metricsQueryContract(PactDslWithProvider builder) {
        return builder
            .given("metrics exist for tenant-123")
            .uponReceiving("a request for hourly aggregated metrics")
            .path("/api/v1/metrics/aggregated")
            .method("GET")
            .query("tenant_id=tenant-123&window=1h&start_time=2026-07-20T00:00:00Z&end_time=2026-07-21T00:00:00Z")
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonArray()
                .minArrayLike(1, 2)
                    .stringValue("tenant_id", "tenant-123")
                    .stringType("metric_name", "http.request.duration")
                    .stringType("service_name", "api-gateway")
                    .datetime("window_start", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-20T10:00:00Z"))
                    .datetime("window_end", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-20T11:00:00Z"))
                    .numberType("count", 1250)
                    .numberType("sum", 15620.5)
                    .numberType("avg", 12.5)
                    .numberType("min", 1.2)
                    .numberType("max", 350.8)
                    .numberType("p50", 10.5)
                    .numberType("p95", 45.2)
                    .numberType("p99", 120.3)
                .closeObject()
                .closeArray()
            )
            .toPact();
    }

    /**
     * Contract: Query API expects to retrieve alert events
     */
    @Pact(consumer = "query-api")
    public RequestResponsePact alertEventsQueryContract(PactDslWithProvider builder) {
        return builder
            .given("alert events exist for tenant-123")
            .uponReceiving("a request for alert events")
            .path("/api/v1/alerts")
            .method("GET")
            .query("tenant_id=tenant-123&status=FIRING&limit=20")
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonArray()
                .minArrayLike(1, 1)
                    .uuid("alert_id")
                    .stringValue("tenant_id", "tenant-123")
                    .stringType("alert_name", "High Error Rate")
                    .stringType("severity", "CRITICAL")
                    .stringValue("status", "FIRING")
                    .datetime("fired_at", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-21T10:15:00Z"))
                    .stringType("service_name", "checkout-service")
                    .object("labels")
                        .stringType("environment", "production")
                        .stringType("region", "us-east-1")
                    .closeObject()
                    .object("annotations")
                        .stringType("summary", "Error rate exceeds 5% threshold")
                        .stringType("description", "Current error rate: 8.5%")
                    .closeObject()
                .closeObject()
                .closeArray()
            )
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "eventsQueryContract")
    void testEventsQuery(au.com.dius.pact.consumer.MockServer mockServer) {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/api/v1/events?tenant_id=tenant-123&limit=10&start_time=2026-07-20T00:00:00Z";
        
        // Act
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody()).contains("tenant-123");
        assertThat(response.getBody()).contains("event_id");
        assertThat(response.getBody()).contains("service_name");
    }

    @Test
    @PactTestFor(pactMethod = "metricsQueryContract")
    void testMetricsQuery(au.com.dius.pact.consumer.MockServer mockServer) {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/api/v1/metrics/aggregated?tenant_id=tenant-123&window=1h&start_time=2026-07-20T00:00:00Z&end_time=2026-07-21T00:00:00Z";
        
        // Act
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody()).contains("tenant-123");
        assertThat(response.getBody()).contains("metric_name");
        assertThat(response.getBody()).contains("p95");
        assertThat(response.getBody()).contains("p99");
    }

    @Test
    @PactTestFor(pactMethod = "alertEventsQueryContract")
    void testAlertEventsQuery(au.com.dius.pact.consumer.MockServer mockServer) {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/api/v1/alerts?tenant_id=tenant-123&status=FIRING&limit=20";
        
        // Act
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody()).contains("tenant-123");
        assertThat(response.getBody()).contains("alert_id");
        assertThat(response.getBody()).contains("FIRING");
        assertThat(response.getBody()).contains("severity");
    }
}
