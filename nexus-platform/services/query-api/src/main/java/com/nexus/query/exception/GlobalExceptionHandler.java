package com.nexus.query.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;

import java.net.URI;
import java.time.Instant;

/**
 * Global exception handler that returns RFC 7807 ProblemDetail responses.
 * Provides consistent error format across all API endpoints.
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final String TYPE_BASE_URI = "https://nexus.observer/errors/";

    /**
     * Handle TraceNotFoundException - returns 404 Not Found.
     */
    @ExceptionHandler(TraceNotFoundException.class)
    public ProblemDetail handleTraceNotFoundException(TraceNotFoundException ex, WebRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problemDetail.setType(URI.create(TYPE_BASE_URI + "trace-not-found"));
        problemDetail.setTitle("Trace Not Found");
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("path", getRequestPath(request));
        return problemDetail;
    }

    /**
     * Handle IncidentNotFoundException - returns 404 Not Found.
     */
    @ExceptionHandler(IncidentNotFoundException.class)
    public ProblemDetail handleIncidentNotFoundException(IncidentNotFoundException ex, WebRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problemDetail.setType(URI.create(TYPE_BASE_URI + "incident-not-found"));
        problemDetail.setTitle("Incident Not Found");
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("path", getRequestPath(request));
        return problemDetail;
    }

    /**
     * Handle ValidationException - returns 400 Bad Request.
     */
    @ExceptionHandler(ValidationException.class)
    public ProblemDetail handleValidationException(ValidationException ex, WebRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                ex.getMessage()
        );
        problemDetail.setType(URI.create(TYPE_BASE_URI + "validation-error"));
        problemDetail.setTitle("Validation Error");
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("path", getRequestPath(request));
        return problemDetail;
    }

    /**
     * Handle RateLimitExceededException - returns 429 Too Many Requests.
     */
    @ExceptionHandler(RateLimitExceededException.class)
    public ProblemDetail handleRateLimitExceededException(RateLimitExceededException ex, WebRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.TOO_MANY_REQUESTS,
                ex.getMessage()
        );
        problemDetail.setType(URI.create(TYPE_BASE_URI + "rate-limit-exceeded"));
        problemDetail.setTitle("Rate Limit Exceeded");
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("path", getRequestPath(request));
        problemDetail.setProperty("retryAfter", 60); // seconds
        return problemDetail;
    }

    /**
     * Handle generic exceptions - returns 500 Internal Server Error.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGenericException(Exception ex, WebRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred"
        );
        problemDetail.setType(URI.create(TYPE_BASE_URI + "internal-error"));
        problemDetail.setTitle("Internal Server Error");
        problemDetail.setProperty("timestamp", Instant.now());
        problemDetail.setProperty("path", getRequestPath(request));
        // Don't expose internal error details in production
        return problemDetail;
    }

    /**
     * Extract the request path from WebRequest.
     */
    private String getRequestPath(WebRequest request) {
        return request.getDescription(false).replace("uri=", "");
    }
}
