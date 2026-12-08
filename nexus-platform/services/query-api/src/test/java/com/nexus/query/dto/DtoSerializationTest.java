package com.nexus.query.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nexus.query.dto.pagination.PaginatedResponse;
import com.nexus.query.dto.pagination.PaginationInfo;
import com.nexus.query.dto.response.IncidentResponseV2;
import com.nexus.query.dto.response.TraceResponseV2;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for DTO serialization to verify camelCase and ISO-8601 timestamp formatting.
 */
class DtoSerializationTest {

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        // Configure Jackson to write dates as ISO-8601 strings, not timestamps
        objectMapper.disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Test
    void traceResponseV2_shouldSerializeToCamelCase() throws Exception {
        // Given
        Instant timestamp = Instant.parse("2024-01-15T10:30:00Z");
        Duration duration = Duration.ofMillis(150);
        TraceResponseV2 trace = new TraceResponseV2(
                "trace-123",
                "span-456",
                "user-service",
                "GET /users",
                timestamp,
                duration,
                200,
                null,
                Map.of("self", "/api/v2/traces/trace-123")
        );

        // When
        String json = objectMapper.writeValueAsString(trace);

        // Then
        assertThat(json).contains("\"traceId\":");
        assertThat(json).contains("\"spanId\":");
        assertThat(json).contains("\"serviceName\":");
        assertThat(json).contains("\"operationName\":");
        assertThat(json).contains("\"statusCode\":");
        assertThat(json).contains("\"timestamp\":\"2024-01-15T10:30:00Z\"");
        assertThat(json).contains("\"duration\":0.150000000"); // ISO-8601 duration
        assertThat(json).contains("\"_links\":");
    }

    @Test
    void incidentResponseV2_shouldSerializeToCamelCase() throws Exception {
        // Given
        Instant openedAt = Instant.parse("2024-01-15T10:30:00Z");
        IncidentResponseV2 incident = new IncidentResponseV2(
                "inc-789",
                "HIGH",
                "OPEN",
                "Service Degradation",
                "Response times increased by 300%",
                openedAt,
                Map.of("self", "/api/v2/incidents/inc-789")
        );

        // When
        String json = objectMapper.writeValueAsString(incident);

        // Then
        assertThat(json).contains("\"incidentId\":");
        assertThat(json).contains("\"severity\":");
        assertThat(json).contains("\"state\":");
        assertThat(json).contains("\"title\":");
        assertThat(json).contains("\"summary\":");
        assertThat(json).contains("\"openedAt\":\"2024-01-15T10:30:00Z\"");
        assertThat(json).contains("\"_links\":");
    }

    @Test
    void paginatedResponse_shouldSerializeCorrectly() throws Exception {
        // Given
        TraceResponseV2 trace = new TraceResponseV2(
                "trace-123",
                "span-456",
                "user-service",
                "GET /users",
                Instant.parse("2024-01-15T10:30:00Z"),
                Duration.ofMillis(150),
                200,
                null,
                Map.of("self", "/api/v2/traces/trace-123")
        );
        
        PaginationInfo pagination = new PaginationInfo(
                "eyJvZmZzZXQiOjEwMH0=",
                100,
                true
        );
        
        PaginatedResponse<TraceResponseV2> response = new PaginatedResponse<>(
                List.of(trace),
                pagination,
                Map.of(
                        "self", "/api/v2/traces?cursor=current",
                        "next", "/api/v2/traces?cursor=eyJvZmZzZXQiOjEwMH0="
                )
        );

        // When
        String json = objectMapper.writeValueAsString(response);

        // Then
        assertThat(json).contains("\"data\":");
        assertThat(json).contains("\"pagination\":");
        assertThat(json).contains("\"cursor\":");
        assertThat(json).contains("\"size\":100");
        assertThat(json).contains("\"hasMore\":true");
        assertThat(json).contains("\"_links\":");
    }

    @Test
    void traceResponseV2_withNullError_shouldNotIncludeErrorField() throws Exception {
        // Given
        TraceResponseV2 trace = new TraceResponseV2(
                "trace-123",
                "span-456",
                "user-service",
                "GET /users",
                Instant.now(),
                Duration.ofMillis(150),
                200,
                null, // null error
                Map.of("self", "/api/v2/traces/trace-123")
        );

        // When
        String json = objectMapper.writeValueAsString(trace);

        // Then
        assertThat(json).doesNotContain("\"error\":");
    }

    @Test
    void traceResponseV2_withError_shouldIncludeErrorField() throws Exception {
        // Given
        TraceResponseV2 trace = new TraceResponseV2(
                "trace-123",
                "span-456",
                "user-service",
                "GET /users",
                Instant.now(),
                Duration.ofMillis(150),
                500,
                "Connection timeout", // error message
                Map.of("self", "/api/v2/traces/trace-123")
        );

        // When
        String json = objectMapper.writeValueAsString(trace);

        // Then
        assertThat(json).contains("\"error\":\"Connection timeout\"");
    }
}
