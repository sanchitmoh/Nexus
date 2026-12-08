package com.nexus.ingestion.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.ingestion.service.IngestionResult;
import com.nexus.ingestion.service.TelemetryIngestionProcessor;
import com.nexus.shared.model.TelemetryEvent;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * REST ingestion endpoints for OTLP JSON (/v1/traces, /v1/metrics, /v1/logs)
 * and direct span ingestion (/v1/ingest/spans).
 */
@RestController
public class OtlpRestController {

    private final TelemetryIngestionProcessor ingestionProcessor;
    private final OtlpJsonParser parser;

    public OtlpRestController(TelemetryIngestionProcessor ingestionProcessor, ObjectMapper objectMapper) {
        this.ingestionProcessor = ingestionProcessor;
        this.parser = new OtlpJsonParser(objectMapper);
    }

    @PostMapping(path = "/v1/traces", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Void>> ingestTraces(
            @RequestBody String body,
            @RequestHeader(value = "X-Tenant-ID", required = false) String tenantHeader
    ) {
        return handle(() -> parser.parseTraces(body, tenantHeader));
    }

    @PostMapping(path = "/v1/metrics", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Void>> ingestMetrics(
            @RequestBody String body,
            @RequestHeader(value = "X-Tenant-ID", required = false) String tenantHeader
    ) {
        return handle(() -> parser.parseMetrics(body, tenantHeader));
    }

    @PostMapping(path = "/v1/logs", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Void>> ingestLogs(
            @RequestBody String body,
            @RequestHeader(value = "X-Tenant-ID", required = false) String tenantHeader
    ) {
        return handle(() -> parser.parseLogs(body, tenantHeader));
    }

    @PostMapping(path = "/v1/ingest/spans", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Void>> ingestDirectSpans(
            @RequestBody String body,
            @RequestHeader(value = "X-Tenant-ID", required = false) String tenantHeader
    ) {
        return handle(() -> parser.parseDirectSpans(body, tenantHeader));
    }

    private Mono<ResponseEntity<Void>> handle(java.util.function.Supplier<List<? extends TelemetryEvent>> parserFn) {
        return Mono.fromCallable(() -> {
            List<? extends TelemetryEvent> events = parserFn.get();
            IngestionResult result = ingestionProcessor.ingest(events);
            if (result.rateLimited() > 0 && result.accepted() == 0) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).<Void>build();
            }
            return ResponseEntity.accepted().<Void>build();
        })
        .subscribeOn(Schedulers.boundedElastic())
        .onErrorResume(IllegalArgumentException.class, ex ->
                Mono.just(ResponseEntity.badRequest().<Void>build()));
    }
}
