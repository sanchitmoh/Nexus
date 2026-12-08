package com.nexus.ingestion.grpc;

import com.nexus.proto.ingestion.v1.ExportLogsRequest;
import com.nexus.proto.ingestion.v1.ExportLogsResponse;
import com.nexus.proto.ingestion.v1.ExportMetricsRequest;
import com.nexus.proto.ingestion.v1.ExportMetricsResponse;
import com.nexus.proto.ingestion.v1.ExportTracesRequest;
import com.nexus.proto.ingestion.v1.ExportTracesResponse;
import com.nexus.proto.ingestion.v1.TelemetryServiceGrpc;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.proto.TelemetryProtoMapper;
import com.nexus.ingestion.service.IngestionResult;
import com.nexus.ingestion.service.TelemetryIngestionProcessor;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class TelemetryIngestionService extends TelemetryServiceGrpc.TelemetryServiceImplBase {

    private final TelemetryIngestionProcessor ingestionProcessor;
    private final TelemetryProtoMapper mapper = new TelemetryProtoMapper();

    public TelemetryIngestionService(TelemetryIngestionProcessor ingestionProcessor) {
        this.ingestionProcessor = ingestionProcessor;
    }

    @Override
    public void exportTraces(ExportTracesRequest request, StreamObserver<ExportTracesResponse> responseObserver) {
        handle(
                request.getSpansList().stream().map(mapper::toDomain).toList(),
                responseObserver,
                result -> mapper.toTraceResponse(mapper.toResult(
                        result.accepted(),
                        result.duplicates(),
                        result.rateLimited(),
                        result.dlqRouted(),
                        result.rejected()
                ))
        );
    }

    @Override
    public void exportMetrics(ExportMetricsRequest request, StreamObserver<ExportMetricsResponse> responseObserver) {
        handle(
                request.getMetricsList().stream().map(mapper::toDomain).toList(),
                responseObserver,
                result -> mapper.toMetricResponse(mapper.toResult(
                        result.accepted(),
                        result.duplicates(),
                        result.rateLimited(),
                        result.dlqRouted(),
                        result.rejected()
                ))
        );
    }

    @Override
    public void exportLogs(ExportLogsRequest request, StreamObserver<ExportLogsResponse> responseObserver) {
        handle(
                request.getLogsList().stream().map(mapper::toDomain).toList(),
                responseObserver,
                result -> mapper.toLogResponse(mapper.toResult(
                        result.accepted(),
                        result.duplicates(),
                        result.rateLimited(),
                        result.dlqRouted(),
                        result.rejected()
                ))
        );
    }

    private <T> void handle(
            List<? extends TelemetryEvent> events,
            StreamObserver<T> responseObserver,
            java.util.function.Function<IngestionResult, T> responseFactory
    ) {
        try {
            IngestionResult result = ingestionProcessor.ingest(events);
            responseObserver.onNext(responseFactory.apply(result));
            responseObserver.onCompleted();
        } catch (RuntimeException exception) {
            log.error("Failed to ingest telemetry batch", exception);
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Failed to ingest telemetry batch")
                    .withCause(exception)
                    .asRuntimeException());
        }
    }
}
