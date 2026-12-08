package com.nexus.query.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * V2 response DTO for trace data with HATEOAS links.
 * Fields use camelCase naming convention and Jackson serializes timestamps as ISO-8601.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TraceResponseV2(
        String traceId,
        String spanId,
        String serviceName,
        String operationName,
        Instant timestamp,
        Duration duration,
        Integer statusCode,
        String error,
        Map<String, String> _links
) {
}
