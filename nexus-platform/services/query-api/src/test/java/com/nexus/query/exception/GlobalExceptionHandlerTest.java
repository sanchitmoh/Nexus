package com.nexus.query.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for GlobalExceptionHandler to verify RFC 7807 ProblemDetail format.
 */
class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;
    private WebRequest webRequest;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/traces");
        webRequest = new ServletWebRequest(request);
    }

    @Test
    void handleTraceNotFoundException_shouldReturnRfc7807Problem() {
        // Given
        TraceNotFoundException exception = new TraceNotFoundException("Trace not found: trace-123");

        // When
        ProblemDetail problem = handler.handleTraceNotFoundException(exception, webRequest);

        // Then
        assertThat(problem.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        assertThat(problem.getTitle()).isEqualTo("Trace Not Found");
        assertThat(problem.getDetail()).isEqualTo("Trace not found: trace-123");
        assertThat(problem.getType()).isEqualTo(URI.create("https://nexus.observer/errors/trace-not-found"));
        assertThat(problem.getProperties()).containsKey("timestamp");
        assertThat(problem.getProperties()).containsKey("path");
    }

    @Test
    void handleIncidentNotFoundException_shouldReturnRfc7807Problem() {
        // Given
        IncidentNotFoundException exception = new IncidentNotFoundException("Incident not found: inc-456");

        // When
        ProblemDetail problem = handler.handleIncidentNotFoundException(exception, webRequest);

        // Then
        assertThat(problem.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        assertThat(problem.getTitle()).isEqualTo("Incident Not Found");
        assertThat(problem.getDetail()).isEqualTo("Incident not found: inc-456");
        assertThat(problem.getType()).isEqualTo(URI.create("https://nexus.observer/errors/incident-not-found"));
        assertThat(problem.getProperties()).containsKey("timestamp");
        assertThat(problem.getProperties()).containsKey("path");
    }

    @Test
    void handleValidationException_shouldReturnRfc7807Problem() {
        // Given
        ValidationException exception = new ValidationException("Invalid limit parameter");

        // When
        ProblemDetail problem = handler.handleValidationException(exception, webRequest);

        // Then
        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getTitle()).isEqualTo("Validation Error");
        assertThat(problem.getDetail()).isEqualTo("Invalid limit parameter");
        assertThat(problem.getType()).isEqualTo(URI.create("https://nexus.observer/errors/validation-error"));
        assertThat(problem.getProperties()).containsKey("timestamp");
        assertThat(problem.getProperties()).containsKey("path");
    }

    @Test
    void handleRateLimitExceededException_shouldReturnRfc7807ProblemWithRetryAfter() {
        // Given
        RateLimitExceededException exception = new RateLimitExceededException("Rate limit exceeded");

        // When
        ProblemDetail problem = handler.handleRateLimitExceededException(exception, webRequest);

        // Then
        assertThat(problem.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        assertThat(problem.getTitle()).isEqualTo("Rate Limit Exceeded");
        assertThat(problem.getDetail()).isEqualTo("Rate limit exceeded");
        assertThat(problem.getType()).isEqualTo(URI.create("https://nexus.observer/errors/rate-limit-exceeded"));
        assertThat(problem.getProperties()).containsKey("timestamp");
        assertThat(problem.getProperties()).containsKey("path");
        assertThat(problem.getProperties()).containsKey("retryAfter");
        assertThat(problem.getProperties().get("retryAfter")).isEqualTo(60);
    }

    @Test
    void handleGenericException_shouldReturnRfc7807Problem() {
        // Given
        Exception exception = new RuntimeException("Unexpected error");

        // When
        ProblemDetail problem = handler.handleGenericException(exception, webRequest);

        // Then
        assertThat(problem.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        assertThat(problem.getTitle()).isEqualTo("Internal Server Error");
        assertThat(problem.getDetail()).isEqualTo("An unexpected error occurred");
        assertThat(problem.getType()).isEqualTo(URI.create("https://nexus.observer/errors/internal-error"));
        assertThat(problem.getProperties()).containsKey("timestamp");
        assertThat(problem.getProperties()).containsKey("path");
    }
}
