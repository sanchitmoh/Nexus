package com.nexus.query.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Map;

/**
 * V2 response DTO for incident data with HATEOAS links.
 * Fields use camelCase naming convention and Jackson serializes timestamps as ISO-8601.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IncidentResponseV2(
        String incidentId,
        String severity,
        String state,
        String title,
        String summary,
        Instant openedAt,
        Map<String, String> _links
) {
}
