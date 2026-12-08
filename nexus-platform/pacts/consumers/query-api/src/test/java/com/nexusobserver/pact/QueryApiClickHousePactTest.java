package com.nexusobserver.pact;

import au.com.dius.pact.consumer.dsl.PactDslJsonArray;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.ParseException;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer contract test for Query API → ClickHouse interaction
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "clickhouse", pactVersion = PactSpecVersion.V3)
public class QueryApiClickHousePactTest {

    @Pact(consumer = "query-api", provider = "clickhouse")
    public RequestResponsePact eventsQueryContract(PactDslWithProvider builder) {
        Map<String, String> requestHeaders = new HashMap<>();
        requestHeaders.put("Content-Type", "text/plain");
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");

        return builder
            .given("events exist for tenant tenant-123")
            .uponReceiving("a request for recent events")
            .path("/")
            .method("POST")
            .headers(requestHeaders)
            .body("SELECT event_id, tenant_id, event_time, event_type, severity FROM events WHERE tenant_id = 'tenant-123' ORDER BY event_time DESC LIMIT 10")
            .willRespondWith()
            .status(200)
            .headers(headers)
            .body(new PactDslJsonArray()
                .object()
                    .stringType("event_id", "evt-123e4567-e89b-12d3-a456-426614174000")
                    .stringMatcher("tenant_id", "tenant-[0-9]+", "tenant-123")
                    .datetime("event_time", "yyyy-MM-dd'T'HH:mm:ss'Z'", Instant.parse("2026-07-20T10:00:00Z"))
                    .stringType("event_type", "user.login")
                    .stringType("severity", "INFO")
                .closeObject()
            )
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "eventsQueryContract")
    public void testQueryApiCanReadEventsFromClickHouse(au.com.dius.pact.consumer.MockServer mockServer) throws IOException, ParseException {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpPost request = new HttpPost(mockServer.getUrl() + "/");
            request.setEntity(new StringEntity(
                "SELECT event_id, tenant_id, event_time, event_type, severity FROM events WHERE tenant_id = 'tenant-123' ORDER BY event_time DESC LIMIT 10",
                ContentType.create("text/plain")));
            
            try (CloseableHttpResponse response = client.execute(request)) {
                assertThat(response.getCode()).isEqualTo(200);
                
                String jsonResponse = EntityUtils.toString(response.getEntity());
                JsonArray events = JsonParser.parseString(jsonResponse).getAsJsonArray();
                
                assertThat(events).isNotEmpty();
                JsonObject firstEvent = events.get(0).getAsJsonObject();
                assertThat(firstEvent.get("event_id").getAsString()).isNotEmpty();
                assertThat(firstEvent.get("tenant_id").getAsString()).startsWith("tenant-");
                assertThat(firstEvent.get("event_type").getAsString()).isNotEmpty();
                assertThat(firstEvent.get("severity").getAsString()).isIn("INFO", "WARN", "ERROR", "DEBUG");
            }
        }
    }

    @Pact(consumer = "query-api", provider = "clickhouse")
    public RequestResponsePact aggregationQueryContract(PactDslWithProvider builder) {
        Map<String, String> requestHeaders = new HashMap<>();
        requestHeaders.put("Content-Type", "text/plain");
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");

        return builder
            .given("events exist for aggregation")
            .uponReceiving("a request for event counts by type")
            .path("/")
            .method("POST")
            .headers(requestHeaders)
            .body("SELECT event_type, count() as count FROM events WHERE tenant_id = 'tenant-123' AND event_time >= now() - INTERVAL 1 HOUR GROUP BY event_type")
            .willRespondWith()
            .status(200)
            .headers(headers)
            .body(new PactDslJsonArray()
                .object()
                    .stringType("event_type", "user.login")
                    .integerType("count", 42)
                .closeObject()
                .object()
                    .stringType("event_type", "user.logout")
                    .integerType("count", 38)
                .closeObject()
            )
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "aggregationQueryContract")
    public void testQueryApiCanAggregateEventsFromClickHouse(au.com.dius.pact.consumer.MockServer mockServer) throws IOException, ParseException {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpPost request = new HttpPost(mockServer.getUrl() + "/");
            request.setEntity(new StringEntity(
                "SELECT event_type, count() as count FROM events WHERE tenant_id = 'tenant-123' AND event_time >= now() - INTERVAL 1 HOUR GROUP BY event_type",
                ContentType.create("text/plain")));
            
            try (CloseableHttpResponse response = client.execute(request)) {
                assertThat(response.getCode()).isEqualTo(200);
                
                String jsonResponse = EntityUtils.toString(response.getEntity());
                JsonArray aggregations = JsonParser.parseString(jsonResponse).getAsJsonArray();
                
                assertThat(aggregations).isNotEmpty();
                for (int i = 0; i < aggregations.size(); i++) {
                    JsonObject agg = aggregations.get(i).getAsJsonObject();
                    assertThat(agg.get("event_type").getAsString()).isNotEmpty();
                    assertThat(agg.get("count").getAsInt()).isGreaterThan(0);
                }
            }
        }
    }

    @Pact(consumer = "query-api", provider = "clickhouse")
    public RequestResponsePact emptyResultContract(PactDslWithProvider builder) {
        Map<String, String> requestHeaders = new HashMap<>();
        requestHeaders.put("Content-Type", "text/plain");
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");

        return builder
            .given("no events exist for tenant tenant-999")
            .uponReceiving("a request for events with no results")
            .path("/")
            .method("POST")
            .headers(requestHeaders)
            .body("SELECT event_id, tenant_id, event_time, event_type FROM events WHERE tenant_id = 'tenant-999' LIMIT 10")
            .willRespondWith()
            .status(200)
            .headers(headers)
            .body(new PactDslJsonArray())
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "emptyResultContract")
    public void testQueryApiHandlesEmptyResults(au.com.dius.pact.consumer.MockServer mockServer) throws IOException, ParseException {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpPost request = new HttpPost(mockServer.getUrl() + "/");
            request.setEntity(new StringEntity(
                "SELECT event_id, tenant_id, event_time, event_type FROM events WHERE tenant_id = 'tenant-999' LIMIT 10",
                ContentType.create("text/plain")));
            
            try (CloseableHttpResponse response = client.execute(request)) {
                assertThat(response.getCode()).isEqualTo(200);
                
                String jsonResponse = EntityUtils.toString(response.getEntity());
                JsonArray events = JsonParser.parseString(jsonResponse).getAsJsonArray();
                
                assertThat(events).isEmpty();
            }
        }
    }
}
