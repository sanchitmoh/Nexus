package com.nexus.ingestion.rest;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.ingestion.service.IngestionResult;
import com.nexus.ingestion.service.TelemetryIngestionProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

class OtlpRestControllerTest {

    private TelemetryIngestionProcessor processor;
    private WebTestClient client;

    @BeforeEach
    void setUp() {
        processor = mock(TelemetryIngestionProcessor.class);
        OtlpRestController controller = new OtlpRestController(processor, new ObjectMapper());
        client = WebTestClient.bindToController(controller).build();
    }

    @Test
    void acceptsValidOtlpTraces() {
        IngestionResult accepted = new IngestionResult();
        accepted.incrementAccepted();
        when(processor.ingest(anyList())).thenReturn(accepted);

        String payload = """
                {
                  "resourceSpans": [{
                    "resource": {"attributes": [{"key": "service.name", "value": {"stringValue": "test-svc"}}]},
                    "scopeSpans": [{"spans": [{
                      "traceId": "00000000000000000000000012345678",
                      "spanId": "12345678",
                      "name": "GET /health",
                      "kind": 2,
                      "startTimeUnixNano": "1700000000000000000",
                      "endTimeUnixNano": "1700000000100000000"
                    }]}]
                  }]
                }
                """;

        client.post().uri("/v1/traces")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(payload)
                .exchange()
                .expectStatus().isAccepted()
                .expectBody().isEmpty();

        verify(processor).ingest(anyList());
    }

    @Test
    void acceptsValidOtlpMetrics() {
        IngestionResult accepted = new IngestionResult();
        accepted.incrementAccepted();
        when(processor.ingest(anyList())).thenReturn(accepted);

        String payload = """
                {
                  "resourceMetrics": [{
                    "resource": {"attributes": [{"key": "service.name", "value": {"stringValue": "test-svc"}}]},
                    "scopeMetrics": [{"metrics": [{
                      "name": "http.server.duration",
                      "unit": "ms",
                      "gauge": {"dataPoints": [{"timeUnixNano": "1700000000000000000", "asDouble": 12.5}]}
                    }]}]
                  }]
                }
                """;

        client.post().uri("/v1/metrics")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(payload)
                .exchange()
                .expectStatus().isAccepted()
                .expectBody().isEmpty();
    }

    @Test
    void acceptsValidOtlpLogs() {
        IngestionResult accepted = new IngestionResult();
        accepted.incrementAccepted();
        when(processor.ingest(anyList())).thenReturn(accepted);

        String payload = """
                {
                  "resourceLogs": [{
                    "resource": {"attributes": [{"key": "service.name", "value": {"stringValue": "test-svc"}}]},
                    "scopeLogs": [{"logRecords": [{
                      "timeUnixNano": "1700000000000000000",
                      "severityNumber": 9,
                      "severityText": "INFO",
                      "body": {"stringValue": "started"}
                    }]}]
                  }]
                }
                """;

        client.post().uri("/v1/logs")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(payload)
                .exchange()
                .expectStatus().isAccepted()
                .expectBody().isEmpty();
    }

    @Test
    void returns429WhenRateLimited() {
        IngestionResult rateLimited = new IngestionResult();
        rateLimited.incrementRateLimited();
        when(processor.ingest(anyList())).thenReturn(rateLimited);

        client.post().uri("/v1/traces")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"resourceSpans\":[]}")
                .exchange()
                .expectStatus().isEqualTo(429);
    }

    @Test
    void returns400OnMalformedJson() {
        client.post().uri("/v1/traces")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("not-json")
                .exchange()
                .expectStatus().isBadRequest();
    }
}
