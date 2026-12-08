package com.nexus.shared.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "signal")
@JsonSubTypes({
        @JsonSubTypes.Type(value = TelemetryEvent.SpanTelemetryEvent.class, name = "TRACE"),
        @JsonSubTypes.Type(value = TelemetryEvent.MetricTelemetryEvent.class, name = "METRIC"),
        @JsonSubTypes.Type(value = TelemetryEvent.LogTelemetryEvent.class, name = "LOG")
})
public sealed interface TelemetryEvent permits TelemetryEvent.SpanTelemetryEvent,
        TelemetryEvent.MetricTelemetryEvent,
        TelemetryEvent.LogTelemetryEvent {

    TelemetrySignal signal();

    String tenantId();

    String serviceName();

    String environment();

    String eventId();

    String routeKey();

    Instant observedAt();

    Map<String, String> tags();

    default TenantRoutingKey routingKey() {
        return new TenantRoutingKey(tenantId(), signal(), routeKey());
    }

    default String fingerprint() {
        return tenantId() + "|" + signal().name() + "|" + routeKey() + "|" + eventId();
    }

    record SpanTelemetryEvent(
            String tenantId,
            String serviceName,
            String environment,
            String eventId,
            String routeKey,
            Instant observedAt,
            String traceId,
            String spanId,
            String parentSpanId,
            String operationName,
            Instant startTime,
            long durationNanos,
            SpanKind kind,
            StatusCode statusCode,
            String statusMessage,
            Map<String, String> attributes,
            Map<String, String> resourceAttributes,
            Map<String, String> tags
    ) implements TelemetryEvent {
        public SpanTelemetryEvent {
            tenantId = normalize(tenantId);
            serviceName = normalize(serviceName);
            environment = normalize(environment);
            eventId = normalize(eventId);
            traceId = normalize(traceId);
            spanId = normalize(spanId);
            parentSpanId = normalize(parentSpanId);
            operationName = normalize(operationName);
            routeKey = computeRouteKey(traceId, spanId, routeKey);
            observedAt = defaultInstant(observedAt);
            startTime = defaultInstant(startTime);
            kind = Objects.requireNonNullElse(kind, SpanKind.INTERNAL);
            statusCode = Objects.requireNonNullElse(statusCode, StatusCode.UNSET);
            statusMessage = normalize(statusMessage);
            attributes = immutableMap(attributes);
            resourceAttributes = immutableMap(resourceAttributes);
            tags = immutableMap(tags);
        }

        @Override
        public TelemetrySignal signal() {
            return TelemetrySignal.TRACE;
        }
    }

    record MetricTelemetryEvent(
            String tenantId,
            String serviceName,
            String environment,
            String eventId,
            String routeKey,
            Instant observedAt,
            String metricName,
            MetricType metricType,
            double value,
            String unit,
            Instant time,
            Map<String, String> labels,
            String exemplarTraceId,
            Map<String, String> tags
    ) implements TelemetryEvent {
        public MetricTelemetryEvent {
            tenantId = normalize(tenantId);
            serviceName = normalize(serviceName);
            environment = normalize(environment);
            eventId = normalize(eventId);
            metricName = normalize(metricName);
            unit = normalize(unit);
            exemplarTraceId = normalize(exemplarTraceId);
            routeKey = computeRouteKey(metricName, exemplarTraceId, routeKey);
            observedAt = defaultInstant(observedAt);
            time = defaultInstant(time);
            metricType = Objects.requireNonNullElse(metricType, MetricType.GAUGE);
            labels = immutableMap(labels);
            tags = immutableMap(tags);
        }

        @Override
        public TelemetrySignal signal() {
            return TelemetrySignal.METRIC;
        }
    }

    record LogTelemetryEvent(
            String tenantId,
            String serviceName,
            String environment,
            String eventId,
            String routeKey,
            Instant observedAt,
            Severity severity,
            String body,
            Instant time,
            String traceId,
            String spanId,
            Map<String, String> attributes,
            Map<String, String> resourceAttributes,
            Map<String, String> tags
    ) implements TelemetryEvent {
        public LogTelemetryEvent {
            tenantId = normalize(tenantId);
            serviceName = normalize(serviceName);
            environment = normalize(environment);
            eventId = normalize(eventId);
            body = normalize(body);
            traceId = normalize(traceId);
            spanId = normalize(spanId);
            routeKey = computeRouteKey(traceId, spanId, routeKey);
            observedAt = defaultInstant(observedAt);
            time = defaultInstant(time);
            severity = Objects.requireNonNullElse(severity, Severity.INFO);
            attributes = immutableMap(attributes);
            resourceAttributes = immutableMap(resourceAttributes);
            tags = immutableMap(tags);
        }

        @Override
        public TelemetrySignal signal() {
            return TelemetrySignal.LOG;
        }
    }

    enum SpanKind {
        INTERNAL,
        SERVER,
        CLIENT,
        PRODUCER,
        CONSUMER
    }

    enum StatusCode {
        UNSET,
        OK,
        ERROR
    }

    enum MetricType {
        GAUGE,
        COUNTER,
        HISTOGRAM,
        SUMMARY
    }

    enum Severity {
        TRACE,
        DEBUG,
        INFO,
        WARN,
        ERROR,
        FATAL
    }

    private static Instant defaultInstant(Instant instant) {
        return instant == null ? Instant.now() : instant;
    }

    private static Map<String, String> immutableMap(Map<String, String> source) {
        return source == null ? Map.of() : Map.copyOf(source);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String computeRouteKey(String primary, String secondary, String candidate) {
        if (candidate != null && !candidate.isBlank()) {
            return candidate.trim();
        }
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }
        return secondary == null ? "" : secondary.trim();
    }
}
