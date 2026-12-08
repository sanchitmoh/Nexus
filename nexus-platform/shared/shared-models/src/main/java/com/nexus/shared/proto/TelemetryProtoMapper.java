package com.nexus.shared.proto;

import com.nexus.proto.common.v1.EventMetadata;
import com.nexus.proto.common.v1.TenantContext;
import com.nexus.proto.common.v1.TraceContext;
import com.nexus.proto.ingestion.v1.AnomalyScoredRecord;
import com.nexus.proto.ingestion.v1.ExportLogsResponse;
import com.nexus.proto.ingestion.v1.ExportMetricsResponse;
import com.nexus.proto.ingestion.v1.ExportResult;
import com.nexus.proto.ingestion.v1.ExportTracesResponse;
import com.nexus.proto.ingestion.v1.LogRecord;
import com.nexus.proto.ingestion.v1.MetricRecord;
import com.nexus.proto.ingestion.v1.SpanRecord;
import com.nexus.proto.ingestion.v1.TelemetryRecord;
import com.nexus.shared.model.AnomalyScoredEvent;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import java.time.Instant;
import java.util.Map;

public final class TelemetryProtoMapper {

    public TelemetryEvent toDomain(TelemetryRecord record) {
        return switch (record.getSignalCase()) {
            case SPAN -> toDomain(record.getSpan());
            case METRIC -> toDomain(record.getMetric());
            case LOG -> toDomain(record.getLog());
            case SIGNAL_NOT_SET -> throw new IllegalArgumentException("TelemetryRecord does not contain a signal payload");
        };
    }

    public TelemetryEvent.SpanTelemetryEvent toDomain(SpanRecord record) {
        TenantContext tenant = record.getTenant();
        EventMetadata metadata = record.getMetadata();
        TraceContext trace = record.getTrace();

        return new TelemetryEvent.SpanTelemetryEvent(
                tenant.getTenantId(),
                tenant.getServiceName(),
                tenant.getEnvironment(),
                metadata.getEventId(),
                metadata.getRouteKey(),
                instant(metadata.getObservedAtUnixNano()),
                trace.getTraceId(),
                trace.getSpanId(),
                trace.getParentSpanId(),
                record.getOperationName(),
                instant(record.getStartTimeUnixNano()),
                record.getDurationNanos(),
                toDomain(record.getKind()),
                toDomain(record.getStatusCode()),
                record.getStatusMessage(),
                record.getAttributesMap(),
                record.getResourceAttributesMap(),
                metadata.getTagsMap()
        );
    }

    public TelemetryEvent.MetricTelemetryEvent toDomain(MetricRecord record) {
        TenantContext tenant = record.getTenant();
        EventMetadata metadata = record.getMetadata();

        return new TelemetryEvent.MetricTelemetryEvent(
                tenant.getTenantId(),
                tenant.getServiceName(),
                tenant.getEnvironment(),
                metadata.getEventId(),
                metadata.getRouteKey(),
                instant(metadata.getObservedAtUnixNano()),
                record.getMetricName(),
                toDomain(record.getMetricType()),
                record.getValue(),
                record.getUnit(),
                instant(record.getTimeUnixNano()),
                record.getLabelsMap(),
                record.getExemplarTraceId(),
                metadata.getTagsMap()
        );
    }

    public TelemetryEvent.LogTelemetryEvent toDomain(LogRecord record) {
        TenantContext tenant = record.getTenant();
        EventMetadata metadata = record.getMetadata();

        return new TelemetryEvent.LogTelemetryEvent(
                tenant.getTenantId(),
                tenant.getServiceName(),
                tenant.getEnvironment(),
                metadata.getEventId(),
                metadata.getRouteKey(),
                instant(metadata.getObservedAtUnixNano()),
                toDomain(record.getSeverity()),
                record.getBody(),
                instant(record.getTimeUnixNano()),
                record.getTraceId(),
                record.getSpanId(),
                record.getAttributesMap(),
                record.getResourceAttributesMap(),
                metadata.getTagsMap()
        );
    }

    public TelemetryRecord toProto(TelemetryEvent event) {
        if (event instanceof TelemetryEvent.SpanTelemetryEvent span) {
            return TelemetryRecord.newBuilder().setSpan(toProto(span)).build();
        }
        if (event instanceof TelemetryEvent.MetricTelemetryEvent metric) {
            return TelemetryRecord.newBuilder().setMetric(toProto(metric)).build();
        }
        if (event instanceof TelemetryEvent.LogTelemetryEvent log) {
            return TelemetryRecord.newBuilder().setLog(toProto(log)).build();
        }
        throw new IllegalArgumentException("Unsupported telemetry event type: " + event.getClass().getName());
    }

    public SpanRecord toProto(TelemetryEvent.SpanTelemetryEvent event) {
        return SpanRecord.newBuilder()
                .setTenant(toProtoTenant(event))
                .setMetadata(toProtoMetadata(event))
                .setTrace(TraceContext.newBuilder()
                        .setTraceId(event.traceId())
                        .setSpanId(event.spanId())
                        .setParentSpanId(event.parentSpanId())
                        .build())
                .setOperationName(event.operationName())
                .setStartTimeUnixNano(toUnixNanos(event.startTime()))
                .setDurationNanos(event.durationNanos())
                .setKind(toProto(event.kind()))
                .setStatusCode(toProto(event.statusCode()))
                .setStatusMessage(event.statusMessage())
                .putAllAttributes(event.attributes())
                .putAllResourceAttributes(event.resourceAttributes())
                .build();
    }

    public MetricRecord toProto(TelemetryEvent.MetricTelemetryEvent event) {
        MetricRecord.Builder builder = MetricRecord.newBuilder()
                .setTenant(toProtoTenant(event))
                .setMetadata(toProtoMetadata(event))
                .setMetricName(event.metricName())
                .setMetricType(toProto(event.metricType()))
                .setValue(event.value())
                .setUnit(event.unit())
                .setTimeUnixNano(toUnixNanos(event.time()))
                .putAllLabels(event.labels());

        if (!event.exemplarTraceId().isBlank()) {
            builder.setExemplarTraceId(event.exemplarTraceId());
        }

        return builder.build();
    }

    public LogRecord toProto(TelemetryEvent.LogTelemetryEvent event) {
        return LogRecord.newBuilder()
                .setTenant(toProtoTenant(event))
                .setMetadata(toProtoMetadata(event))
                .setSeverity(toProto(event.severity()))
                .setBody(event.body())
                .setTimeUnixNano(toUnixNanos(event.time()))
                .setTraceId(event.traceId())
                .setSpanId(event.spanId())
                .putAllAttributes(event.attributes())
                .putAllResourceAttributes(event.resourceAttributes())
                .build();
    }

    public AnomalyScoredRecord toProto(AnomalyScoredEvent event) {
        AnomalyScoredRecord.Builder builder = AnomalyScoredRecord.newBuilder()
                .setTenant(TenantContext.newBuilder()
                        .setTenantId(blankToEmpty(event.tenantId()))
                        .setServiceName(blankToEmpty(event.serviceName()))
                        .build())
                .setMetadata(EventMetadata.newBuilder()
                        .setEventId(blankToEmpty(event.eventId()))
                        .setRouteKey(blankToEmpty(event.routeKey()))
                        .setObservedAtUnixNano(toUnixNanos(event.observedAt()))
                        .setSchemaVersion("1")
                        .setSource("shared-models")
                        .build())
                .setSourceEventId(blankToEmpty(event.sourceEventId()))
                .setScore(event.score())
                .setModelName(blankToEmpty(event.modelName()))
                .setReason(blankToEmpty(event.reason()))
                .putAllDimensions(event.dimensions());

        if (event.sourceEvent() != null) {
            builder.setSourceEvent(toProto(event.sourceEvent()));
        }

        return builder.build();
    }

    public AnomalyScoredEvent toDomain(AnomalyScoredRecord record) {
        TenantContext tenant = record.getTenant();
        EventMetadata metadata = record.getMetadata();
        TelemetryEvent sourceEvent = record.hasSourceEvent() ? toDomain(record.getSourceEvent()) : null;

        return new AnomalyScoredEvent(
                tenant.getTenantId(),
                tenant.getServiceName(),
                metadata.getEventId(),
                metadata.getRouteKey(),
                instant(metadata.getObservedAtUnixNano()),
                record.getSourceEventId(),
                record.getScore(),
                record.getModelName(),
                record.getReason(),
                sourceEvent,
                record.getDimensionsMap()
        );
    }

    public ExportTracesResponse toTraceResponse(ExportResult result) {
        return ExportTracesResponse.newBuilder().setResult(result).build();
    }

    public ExportMetricsResponse toMetricResponse(ExportResult result) {
        return ExportMetricsResponse.newBuilder().setResult(result).build();
    }

    public ExportLogsResponse toLogResponse(ExportResult result) {
        return ExportLogsResponse.newBuilder().setResult(result).build();
    }

    public ExportResult toResult(int accepted, int duplicates, int rateLimited, int dlqRouted, int rejected) {
        return ExportResult.newBuilder()
                .setAccepted(accepted)
                .setDuplicates(duplicates)
                .setRateLimited(rateLimited)
                .setDlqRouted(dlqRouted)
                .setRejected(rejected)
                .build();
    }

    private TenantContext toProtoTenant(TelemetryEvent event) {
        return TenantContext.newBuilder()
                .setTenantId(blankToEmpty(event.tenantId()))
                .setServiceName(blankToEmpty(event.serviceName()))
                .setEnvironment(blankToEmpty(event.environment()))
                .build();
    }

    private EventMetadata toProtoMetadata(TelemetryEvent event) {
        return EventMetadata.newBuilder()
                .setEventId(blankToEmpty(event.eventId()))
                .setRouteKey(blankToEmpty(event.routeKey()))
                .setObservedAtUnixNano(toUnixNanos(event.observedAt()))
                .setSchemaVersion("1")
                .setSource("ingestion-gateway")
                .putAllTags(event.tags())
                .build();
    }

    private TelemetryEvent.SpanKind toDomain(com.nexus.proto.ingestion.v1.SpanKind kind) {
        return switch (kind) {
            case SPAN_KIND_SERVER -> TelemetryEvent.SpanKind.SERVER;
            case SPAN_KIND_CLIENT -> TelemetryEvent.SpanKind.CLIENT;
            case SPAN_KIND_PRODUCER -> TelemetryEvent.SpanKind.PRODUCER;
            case SPAN_KIND_CONSUMER -> TelemetryEvent.SpanKind.CONSUMER;
            case SPAN_KIND_INTERNAL, SPAN_KIND_UNSPECIFIED, UNRECOGNIZED -> TelemetryEvent.SpanKind.INTERNAL;
        };
    }

    private TelemetryEvent.StatusCode toDomain(com.nexus.proto.ingestion.v1.SpanStatusCode statusCode) {
        return switch (statusCode) {
            case SPAN_STATUS_CODE_OK -> TelemetryEvent.StatusCode.OK;
            case SPAN_STATUS_CODE_ERROR -> TelemetryEvent.StatusCode.ERROR;
            case SPAN_STATUS_CODE_UNSPECIFIED, UNRECOGNIZED -> TelemetryEvent.StatusCode.UNSET;
        };
    }

    private TelemetryEvent.MetricType toDomain(com.nexus.proto.ingestion.v1.MetricType metricType) {
        return switch (metricType) {
            case METRIC_TYPE_COUNTER -> TelemetryEvent.MetricType.COUNTER;
            case METRIC_TYPE_HISTOGRAM -> TelemetryEvent.MetricType.HISTOGRAM;
            case METRIC_TYPE_SUMMARY -> TelemetryEvent.MetricType.SUMMARY;
            case METRIC_TYPE_GAUGE, METRIC_TYPE_UNSPECIFIED, UNRECOGNIZED -> TelemetryEvent.MetricType.GAUGE;
        };
    }

    private TelemetryEvent.Severity toDomain(com.nexus.proto.ingestion.v1.LogSeverity severity) {
        return switch (severity) {
            case LOG_SEVERITY_TRACE -> TelemetryEvent.Severity.TRACE;
            case LOG_SEVERITY_DEBUG -> TelemetryEvent.Severity.DEBUG;
            case LOG_SEVERITY_WARN -> TelemetryEvent.Severity.WARN;
            case LOG_SEVERITY_ERROR -> TelemetryEvent.Severity.ERROR;
            case LOG_SEVERITY_FATAL -> TelemetryEvent.Severity.FATAL;
            case LOG_SEVERITY_INFO, LOG_SEVERITY_UNSPECIFIED, UNRECOGNIZED -> TelemetryEvent.Severity.INFO;
        };
    }

    private com.nexus.proto.ingestion.v1.SpanKind toProto(TelemetryEvent.SpanKind kind) {
        return switch (kind) {
            case SERVER -> com.nexus.proto.ingestion.v1.SpanKind.SPAN_KIND_SERVER;
            case CLIENT -> com.nexus.proto.ingestion.v1.SpanKind.SPAN_KIND_CLIENT;
            case PRODUCER -> com.nexus.proto.ingestion.v1.SpanKind.SPAN_KIND_PRODUCER;
            case CONSUMER -> com.nexus.proto.ingestion.v1.SpanKind.SPAN_KIND_CONSUMER;
            case INTERNAL -> com.nexus.proto.ingestion.v1.SpanKind.SPAN_KIND_INTERNAL;
        };
    }

    private com.nexus.proto.ingestion.v1.SpanStatusCode toProto(TelemetryEvent.StatusCode statusCode) {
        return switch (statusCode) {
            case OK -> com.nexus.proto.ingestion.v1.SpanStatusCode.SPAN_STATUS_CODE_OK;
            case ERROR -> com.nexus.proto.ingestion.v1.SpanStatusCode.SPAN_STATUS_CODE_ERROR;
            case UNSET -> com.nexus.proto.ingestion.v1.SpanStatusCode.SPAN_STATUS_CODE_UNSPECIFIED;
        };
    }

    private com.nexus.proto.ingestion.v1.MetricType toProto(TelemetryEvent.MetricType metricType) {
        return switch (metricType) {
            case COUNTER -> com.nexus.proto.ingestion.v1.MetricType.METRIC_TYPE_COUNTER;
            case HISTOGRAM -> com.nexus.proto.ingestion.v1.MetricType.METRIC_TYPE_HISTOGRAM;
            case SUMMARY -> com.nexus.proto.ingestion.v1.MetricType.METRIC_TYPE_SUMMARY;
            case GAUGE -> com.nexus.proto.ingestion.v1.MetricType.METRIC_TYPE_GAUGE;
        };
    }

    private com.nexus.proto.ingestion.v1.LogSeverity toProto(TelemetryEvent.Severity severity) {
        return switch (severity) {
            case TRACE -> com.nexus.proto.ingestion.v1.LogSeverity.LOG_SEVERITY_TRACE;
            case DEBUG -> com.nexus.proto.ingestion.v1.LogSeverity.LOG_SEVERITY_DEBUG;
            case WARN -> com.nexus.proto.ingestion.v1.LogSeverity.LOG_SEVERITY_WARN;
            case ERROR -> com.nexus.proto.ingestion.v1.LogSeverity.LOG_SEVERITY_ERROR;
            case FATAL -> com.nexus.proto.ingestion.v1.LogSeverity.LOG_SEVERITY_FATAL;
            case INFO -> com.nexus.proto.ingestion.v1.LogSeverity.LOG_SEVERITY_INFO;
        };
    }

    private Instant instant(long unixNanos) {
        if (unixNanos <= 0) {
            return Instant.now();
        }
        return Instant.ofEpochSecond(
                unixNanos / 1_000_000_000L,
                unixNanos % 1_000_000_000L
        );
    }

    private long toUnixNanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }

    private String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
