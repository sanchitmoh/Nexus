package com.nexus.shared.proto;

import com.google.protobuf.ByteString;
import com.nexus.proto.common.v1.EventMetadata;
import com.nexus.proto.common.v1.TenantContext;
import com.nexus.proto.dlq.v1.DlqAttempt;
import com.nexus.proto.dlq.v1.DlqDisposition;
import com.nexus.proto.dlq.v1.DlqEnvelopeRecord;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import java.time.Instant;
import java.util.List;

public final class DlqProtoMapper {

    private final TelemetryProtoMapper telemetryMapper = new TelemetryProtoMapper();

    public DlqEnvelopeRecord toProto(DlqEnvelope envelope) {
        DlqEnvelopeRecord.Builder builder = DlqEnvelopeRecord.newBuilder()
                .setTenant(TenantContext.newBuilder()
                        .setTenantId(blankToEmpty(envelope.tenantId()))
                        .setServiceName(blankToEmpty(envelope.serviceName()))
                        .build())
                .setMetadata(EventMetadata.newBuilder()
                        .setEventId(blankToEmpty(envelope.eventId()))
                        .setRouteKey(blankToEmpty(envelope.routeKey()))
                        .setObservedAtUnixNano(toUnixNanos(envelope.failedAt()))
                        .setSchemaVersion("1")
                        .setSource("ingestion-gateway")
                        .build())
                .setSourceTopic(blankToEmpty(envelope.sourceTopic()))
                .setSourcePartition(envelope.sourcePartition())
                .setSourceOffset(envelope.sourceOffset())
                .setErrorCode(blankToEmpty(envelope.errorCode()))
                .setErrorMessage(blankToEmpty(envelope.errorMessage()))
                .setErrorDetail(blankToEmpty(envelope.errorDetail()))
                .setFailedAtUnixNano(toUnixNanos(envelope.failedAt()))
                .setRawPayload(ByteString.copyFrom(envelope.rawPayload()))
                .setDisposition(toProto(envelope.disposition()))
                .putAllHeaders(envelope.headers())
                .addAllAttempts(toProtoAttempts(envelope.attempts()));

        if (envelope.originalEvent() != null) {
            builder.setOriginalEvent(telemetryMapper.toProto(envelope.originalEvent()));
        }

        return builder.build();
    }

    public DlqEnvelope toDomain(DlqEnvelopeRecord record) {
        TenantContext tenant = record.getTenant();
        EventMetadata metadata = record.getMetadata();
        TelemetryEvent originalEvent = record.hasOriginalEvent() ? telemetryMapper.toDomain(record.getOriginalEvent()) : null;
        TelemetrySignal signal = originalEvent == null ? TelemetrySignal.LOG : originalEvent.signal();

        return new DlqEnvelope(
                metadata.getEventId(),
                tenant.getTenantId(),
                tenant.getServiceName(),
                metadata.getRouteKey(),
                signal,
                record.getSourceTopic(),
                record.getSourcePartition(),
                record.getSourceOffset(),
                record.getErrorCode(),
                record.getErrorMessage(),
                record.getErrorDetail(),
                instant(record.getFailedAtUnixNano()),
                originalEvent,
                record.getRawPayload().toByteArray(),
                toDomain(record.getDisposition()),
                record.getAttemptsList().stream()
                        .map(this::toDomain)
                        .toList(),
                record.getHeadersMap()
        );
    }

    private List<DlqAttempt> toProtoAttempts(List<DlqEnvelope.Attempt> attempts) {
        return attempts.stream()
                .map(attempt -> DlqAttempt.newBuilder()
                        .setAttemptNumber(attempt.attemptNumber())
                        .setAttemptedAtUnixNano(toUnixNanos(attempt.attemptedAt()))
                        .setDisposition(toProto(attempt.disposition()))
                        .setActor(blankToEmpty(attempt.actor()))
                        .setNote(blankToEmpty(attempt.note()))
                        .build())
                .toList();
    }

    private DlqEnvelope.Attempt toDomain(DlqAttempt attempt) {
        return new DlqEnvelope.Attempt(
                attempt.getAttemptNumber(),
                instant(attempt.getAttemptedAtUnixNano()),
                toDomain(attempt.getDisposition()),
                attempt.getActor(),
                attempt.getNote()
        );
    }

    private DlqDisposition toProto(DlqEnvelope.Disposition disposition) {
        return switch (disposition) {
            case REPLAYED -> DlqDisposition.DLQ_DISPOSITION_REPLAYED;
            case DISCARDED -> DlqDisposition.DLQ_DISPOSITION_DISCARDED;
            case PENDING -> DlqDisposition.DLQ_DISPOSITION_PENDING;
        };
    }

    private DlqEnvelope.Disposition toDomain(DlqDisposition disposition) {
        return switch (disposition) {
            case DLQ_DISPOSITION_REPLAYED -> DlqEnvelope.Disposition.REPLAYED;
            case DLQ_DISPOSITION_DISCARDED -> DlqEnvelope.Disposition.DISCARDED;
            case DLQ_DISPOSITION_PENDING, DLQ_DISPOSITION_UNSPECIFIED, UNRECOGNIZED -> DlqEnvelope.Disposition.PENDING;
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
