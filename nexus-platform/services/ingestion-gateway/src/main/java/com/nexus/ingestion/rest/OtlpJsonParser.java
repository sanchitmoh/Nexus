package com.nexus.ingestion.rest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.shared.model.TelemetryEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Parses OTLP JSON payloads (and direct REST span payloads) into internal {@link TelemetryEvent} records.
 */
public final class OtlpJsonParser {

    private final ObjectMapper objectMapper;

    public OtlpJsonParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<TelemetryEvent.SpanTelemetryEvent> parseTraces(String json, String headerTenantId) {
        JsonNode root = parseTree(json);
        JsonNode resourceSpans = root.path("resourceSpans");
        if (!resourceSpans.isArray()) {
            throw new IllegalArgumentException("Expected 'resourceSpans' array in OTLP trace payload");
        }

        List<TelemetryEvent.SpanTelemetryEvent> events = new ArrayList<>();
        for (JsonNode resourceSpan : resourceSpans) {
            Map<String, String> resourceAttrs = extractAttributes(resourceSpan.path("resource").path("attributes"));
            String tenantId = resolveTenant(headerTenantId, resourceAttrs);
            String serviceName = resolveServiceName(resourceAttrs);
            String environment = resolveEnvironment(resourceAttrs);

            for (JsonNode scopeSpan : resourceSpan.path("scopeSpans")) {
                for (JsonNode span : scopeSpan.path("spans")) {
                    String traceId = nonEmptyOrDefault(span.path("traceId").asText(""), UUID.randomUUID().toString());
                    String spanId = nonEmptyOrDefault(span.path("spanId").asText(""), UUID.randomUUID().toString());
                    String parentSpanId = span.path("parentSpanId").asText("");
                    String operationName = nonEmptyOrDefault(span.path("name").asText(""), "unknown-operation");
                    Instant startTime = parseUnixNano(span.path("startTimeUnixNano"), Instant.now());
                    Instant endTime = parseUnixNano(span.path("endTimeUnixNano"), startTime);
                    long durationNanos = Math.max(0L, toNanos(endTime) - toNanos(startTime));
                    Map<String, String> attrs = extractAttributes(span.path("attributes"));

                    events.add(new TelemetryEvent.SpanTelemetryEvent(
                            tenantId,
                            serviceName,
                            environment,
                            spanId,
                            traceId,
                            Instant.now(),
                            traceId,
                            spanId,
                            parentSpanId,
                            operationName,
                            startTime,
                            durationNanos,
                            mapSpanKind(span.path("kind").asInt(1)),
                            mapStatusCode(span.path("status").path("code")),
                            span.path("status").path("message").asText(""),
                            attrs,
                            resourceAttrs,
                            Map.of()
                    ));
                }
            }
        }
        return events;
    }

    public List<TelemetryEvent.MetricTelemetryEvent> parseMetrics(String json, String headerTenantId) {
        JsonNode root = parseTree(json);
        JsonNode resourceMetrics = root.path("resourceMetrics");
        if (!resourceMetrics.isArray()) {
            throw new IllegalArgumentException("Expected 'resourceMetrics' array in OTLP metrics payload");
        }

        List<TelemetryEvent.MetricTelemetryEvent> events = new ArrayList<>();
        for (JsonNode rm : resourceMetrics) {
            Map<String, String> resourceAttrs = extractAttributes(rm.path("resource").path("attributes"));
            String tenantId = resolveTenant(headerTenantId, resourceAttrs);
            String serviceName = resolveServiceName(resourceAttrs);
            String environment = resolveEnvironment(resourceAttrs);

            for (JsonNode sm : rm.path("scopeMetrics")) {
                for (JsonNode metric : sm.path("metrics")) {
                    String metricName = nonEmptyOrDefault(metric.path("name").asText(""), "unknown.metric");
                    String unit = metric.path("unit").asText("");
                    extractMetricDataPoints(metric, metricName, unit, tenantId, serviceName, environment, events);
                }
            }
        }
        return events;
    }

    public List<TelemetryEvent.LogTelemetryEvent> parseLogs(String json, String headerTenantId) {
        JsonNode root = parseTree(json);
        JsonNode resourceLogs = root.path("resourceLogs");
        if (!resourceLogs.isArray()) {
            throw new IllegalArgumentException("Expected 'resourceLogs' array in OTLP logs payload");
        }

        List<TelemetryEvent.LogTelemetryEvent> events = new ArrayList<>();
        for (JsonNode rl : resourceLogs) {
            Map<String, String> resourceAttrs = extractAttributes(rl.path("resource").path("attributes"));
            String tenantId = resolveTenant(headerTenantId, resourceAttrs);
            String serviceName = resolveServiceName(resourceAttrs);
            String environment = resolveEnvironment(resourceAttrs);

            for (JsonNode sl : rl.path("scopeLogs")) {
                for (JsonNode logRecord : sl.path("logRecords")) {
                    String body = extractAnyValue(logRecord.path("body"));
                    if (body.isBlank()) {
                        body = "log";
                    }
                    Instant time = parseUnixNano(logRecord.path("timeUnixNano"), Instant.now());
                    String traceId = logRecord.path("traceId").asText("");
                    String spanId = logRecord.path("spanId").asText("");
                    Map<String, String> attrs = extractAttributes(logRecord.path("attributes"));
                    String eventId = UUID.randomUUID().toString();

                    events.add(new TelemetryEvent.LogTelemetryEvent(
                            tenantId,
                            serviceName,
                            environment,
                            eventId,
                            traceId.isBlank() ? eventId : traceId,
                            Instant.now(),
                            mapSeverity(logRecord.path("severityNumber").asInt(9), logRecord.path("severityText").asText("")),
                            body,
                            time,
                            traceId,
                            spanId,
                            attrs,
                            resourceAttrs,
                            Map.of()
                    ));
                }
            }
        }
        return events;
    }

    public List<TelemetryEvent.SpanTelemetryEvent> parseDirectSpans(String json, String headerTenantId) {
        JsonNode root = parseTree(json);
        List<JsonNode> nodes = new ArrayList<>();
        if (root.isArray()) {
            root.forEach(nodes::add);
        } else if (root.isObject()) {
            nodes.add(root);
        } else {
            throw new IllegalArgumentException("Expected JSON object or array for direct span ingestion");
        }

        List<TelemetryEvent.SpanTelemetryEvent> events = new ArrayList<>();
        for (JsonNode node : nodes) {
            Map<String, String> resourceAttrs = extractStringMap(node.path("resourceAttributes"));
            Map<String, String> attrs = extractStringMap(node.path("attributes"));
            String tenantId = nonEmptyOrDefault(
                    headerTenantId != null && !headerTenantId.isBlank() ? headerTenantId : node.path("tenantId").asText(""),
                    "default");
            String serviceName = nonEmptyOrDefault(
                    node.path("serviceName").asText(""),
                    resolveServiceName(resourceAttrs));
            String environment = nonEmptyOrDefault(
                    node.path("environment").asText(""),
                    resolveEnvironment(resourceAttrs));
            String spanId = nonEmptyOrDefault(
                    firstNonBlank(node.path("spanId").asText(""), node.path("span_id").asText("")),
                    UUID.randomUUID().toString());
            String traceId = nonEmptyOrDefault(
                    firstNonBlank(node.path("traceId").asText(""), node.path("trace_id").asText("")),
                    spanId);
            String parentSpanId = firstNonBlank(node.path("parentSpanId").asText(""), node.path("parent_span_id").asText(""));
            String operationName = nonEmptyOrDefault(
                    firstNonBlank(node.path("operationName").asText(""), node.path("name").asText("")),
                    "http.request");
            Instant startTime = parseIsoOrNow(firstNonBlank(node.path("startTime").asText(""), node.path("timestamp").asText("")));
            long durationNanos = node.path("durationNanos").asLong(0L);

            events.add(new TelemetryEvent.SpanTelemetryEvent(
                    tenantId,
                    serviceName,
                    environment,
                    spanId,
                    traceId,
                    Instant.now(),
                    traceId,
                    spanId,
                    parentSpanId,
                    operationName,
                    startTime,
                    durationNanos,
                    parseSpanKind(node.path("spanKind").asText("SERVER")),
                    parseStatusCode(node.path("statusCode").asText("OK")),
                    node.path("statusMessage").asText(""),
                    attrs,
                    resourceAttrs,
                    Map.of()
            ));
        }
        return events;
    }

    private void extractMetricDataPoints(
            JsonNode metric,
            String metricName,
            String unit,
            String tenantId,
            String serviceName,
            String environment,
            List<TelemetryEvent.MetricTelemetryEvent> events
    ) {
        if (metric.has("gauge")) {
            addDataPoints(metric.path("gauge").path("dataPoints"), TelemetryEvent.MetricType.GAUGE,
                    metricName, unit, tenantId, serviceName, environment, events);
        }
        if (metric.has("sum")) {
            addDataPoints(metric.path("sum").path("dataPoints"), TelemetryEvent.MetricType.COUNTER,
                    metricName, unit, tenantId, serviceName, environment, events);
        }
        if (metric.has("histogram")) {
            addDataPoints(metric.path("histogram").path("dataPoints"), TelemetryEvent.MetricType.HISTOGRAM,
                    metricName, unit, tenantId, serviceName, environment, events);
        }
        if (metric.has("summary")) {
            addDataPoints(metric.path("summary").path("dataPoints"), TelemetryEvent.MetricType.SUMMARY,
                    metricName, unit, tenantId, serviceName, environment, events);
        }
    }

    private void addDataPoints(
            JsonNode dataPoints,
            TelemetryEvent.MetricType type,
            String metricName,
            String unit,
            String tenantId,
            String serviceName,
            String environment,
            List<TelemetryEvent.MetricTelemetryEvent> events
    ) {
        for (JsonNode dp : dataPoints) {
            double value = extractNumericValue(dp);
            Instant time = parseUnixNano(dp.path("timeUnixNano"), Instant.now());
            Map<String, String> labels = extractAttributes(dp.path("attributes"));
            events.add(new TelemetryEvent.MetricTelemetryEvent(
                    tenantId,
                    serviceName,
                    environment,
                    UUID.randomUUID().toString(),
                    metricName,
                    Instant.now(),
                    metricName,
                    type,
                    value,
                    unit,
                    time,
                    labels,
                    "",
                    Map.of()
            ));
        }
    }

    private JsonNode parseTree(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Empty request body");
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid JSON payload: " + ex.getMessage(), ex);
        }
    }

    private static Map<String, String> extractAttributes(JsonNode attrsNode) {
        Map<String, String> result = new HashMap<>();
        if (attrsNode.isArray()) {
            for (JsonNode attr : attrsNode) {
                String key = attr.path("key").asText("");
                if (!key.isBlank()) {
                    result.put(key, extractAnyValue(attr.path("value")));
                }
            }
        }
        return result;
    }

    private static Map<String, String> extractStringMap(JsonNode node) {
        Map<String, String> result = new HashMap<>();
        if (node.isObject()) {
            node.properties().forEach(entry -> result.put(entry.getKey(), entry.getValue().asText("")));
        }
        return result;
    }

    private static String extractAnyValue(JsonNode valueNode) {
        if (valueNode == null || valueNode.isMissingNode() || valueNode.isNull()) {
            return "";
        }
        if (valueNode.isTextual() || valueNode.isNumber() || valueNode.isBoolean()) {
            return valueNode.asText("");
        }
        if (valueNode.has("stringValue")) {
            return valueNode.path("stringValue").asText("");
        }
        if (valueNode.has("intValue")) {
            return valueNode.path("intValue").asText("");
        }
        if (valueNode.has("doubleValue")) {
            return valueNode.path("doubleValue").asText("");
        }
        if (valueNode.has("boolValue")) {
            return valueNode.path("boolValue").asText("");
        }
        return valueNode.toString();
    }

    private static double extractNumericValue(JsonNode dp) {
        if (dp.has("asDouble")) {
            return dp.path("asDouble").asDouble(0.0);
        }
        if (dp.has("asInt")) {
            return dp.path("asInt").asDouble(0.0);
        }
        if (dp.has("sum")) {
            return dp.path("sum").asDouble(0.0);
        }
        if (dp.has("count")) {
            return dp.path("count").asDouble(0.0);
        }
        return 0.0;
    }

    private static Instant parseUnixNano(JsonNode node, Instant fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        try {
            long nanos = Long.parseLong(node.asText("0"));
            if (nanos <= 0L) {
                return fallback;
            }
            return Instant.ofEpochSecond(nanos / 1_000_000_000L, nanos % 1_000_000_000L);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static Instant parseIsoOrNow(String value) {
        if (value == null || value.isBlank()) {
            return Instant.now();
        }
        try {
            return Instant.parse(value);
        } catch (RuntimeException ex) {
            return Instant.now();
        }
    }

    private static long toNanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }

    private static String resolveTenant(String headerTenantId, Map<String, String> resourceAttrs) {
        if (headerTenantId != null && !headerTenantId.isBlank()) {
            return headerTenantId.trim();
        }
        return nonEmptyOrDefault(
                firstNonBlank(resourceAttrs.get("tenant.id"), resourceAttrs.get("nexus.tenant_id")),
                "default");
    }

    private static String resolveServiceName(Map<String, String> resourceAttrs) {
        return nonEmptyOrDefault(resourceAttrs.get("service.name"), "unknown-service");
    }

    private static String resolveEnvironment(Map<String, String> resourceAttrs) {
        return nonEmptyOrDefault(resourceAttrs.get("deployment.environment"), "production");
    }

    private static TelemetryEvent.SpanKind mapSpanKind(int kind) {
        return switch (kind) {
            case 2 -> TelemetryEvent.SpanKind.SERVER;
            case 3 -> TelemetryEvent.SpanKind.CLIENT;
            case 4 -> TelemetryEvent.SpanKind.PRODUCER;
            case 5 -> TelemetryEvent.SpanKind.CONSUMER;
            default -> TelemetryEvent.SpanKind.INTERNAL;
        };
    }

    private static TelemetryEvent.SpanKind parseSpanKind(String kind) {
        try {
            return TelemetryEvent.SpanKind.valueOf(kind.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return TelemetryEvent.SpanKind.SERVER;
        }
    }

    private static TelemetryEvent.StatusCode mapStatusCode(JsonNode codeNode) {
        if (codeNode.isInt()) {
            return switch (codeNode.asInt(0)) {
                case 1 -> TelemetryEvent.StatusCode.OK;
                case 2 -> TelemetryEvent.StatusCode.ERROR;
                default -> TelemetryEvent.StatusCode.UNSET;
            };
        }
        return parseStatusCode(codeNode.asText("UNSET"));
    }

    private static TelemetryEvent.StatusCode parseStatusCode(String code) {
        try {
            return TelemetryEvent.StatusCode.valueOf(code.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return TelemetryEvent.StatusCode.UNSET;
        }
    }

    private static TelemetryEvent.Severity mapSeverity(int severityNumber, String severityText) {
        if (!severityText.isBlank()) {
            try {
                return TelemetryEvent.Severity.valueOf(severityText.toUpperCase());
            } catch (IllegalArgumentException ignored) {
                // Fall back to numeric severity mapping.
            }
        }
        if (severityNumber >= 21) {
            return TelemetryEvent.Severity.FATAL;
        }
        if (severityNumber >= 17) {
            return TelemetryEvent.Severity.ERROR;
        }
        if (severityNumber >= 13) {
            return TelemetryEvent.Severity.WARN;
        }
        if (severityNumber >= 9) {
            return TelemetryEvent.Severity.INFO;
        }
        if (severityNumber >= 5) {
            return TelemetryEvent.Severity.DEBUG;
        }
        return TelemetryEvent.Severity.TRACE;
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second == null ? "" : second;
    }

    private static String nonEmptyOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }
}
