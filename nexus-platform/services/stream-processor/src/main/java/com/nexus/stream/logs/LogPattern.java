package com.nexus.stream.logs;

import java.io.Serializable;

public record LogPattern(
        String id,
        String expression,
        String severity,
        String description
) implements Serializable {
    public LogPattern {
        id = id == null || id.isBlank() ? expression : id.trim();
        expression = expression == null ? "" : expression;
        severity = severity == null || severity.isBlank() ? "WARN" : severity.trim();
        description = description == null ? "" : description.trim();
    }
}
