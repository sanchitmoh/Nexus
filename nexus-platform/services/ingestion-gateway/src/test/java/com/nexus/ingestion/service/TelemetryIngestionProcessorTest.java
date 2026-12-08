package com.nexus.ingestion.service;

import com.nexus.ingestion.dedupe.RotatingBloomFilterDeduplicator;
import com.nexus.ingestion.kafka.DlqPublisher;
import com.nexus.ingestion.kafka.TelemetryPublisher;
import com.nexus.ingestion.rate.RedisLuaRateLimiter;
import com.nexus.ingestion.routing.ConsistentHashRouter;
import com.nexus.ingestion.routing.RoutingDecision;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetrySignal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelemetryIngestionProcessorTest {

    @Test
    void publishesValidTelemetry() {
        RedisLuaRateLimiter rateLimiter = mock(RedisLuaRateLimiter.class);
        RotatingBloomFilterDeduplicator deduplicator = mock(RotatingBloomFilterDeduplicator.class);
        ConsistentHashRouter router = mock(ConsistentHashRouter.class);
        TelemetryPublisher publisher = mock(TelemetryPublisher.class);
        DlqPublisher dlqPublisher = mock(DlqPublisher.class);

        when(rateLimiter.tryAcquire("tenant-a", 1)).thenReturn(true);
        when(deduplicator.isDuplicate(any(TelemetryEvent.class))).thenReturn(false);
        when(router.route(any(TelemetryEvent.class))).thenReturn(new RoutingDecision("raw.traces", 1));

        TelemetryIngestionProcessor processor = new TelemetryIngestionProcessor(
                rateLimiter,
                deduplicator,
                router,
                publisher,
                dlqPublisher
        );

        IngestionResult result = processor.ingest(List.of(validSpan()));

        assertThat(result.accepted()).isEqualTo(1);
        verify(publisher).publish(any(TelemetryEvent.class), any(RoutingDecision.class));
        verify(dlqPublisher, never()).publish(any(DlqEnvelope.class));
    }

    @Test
    void routesInvalidTelemetryToDlq() {
        RedisLuaRateLimiter rateLimiter = mock(RedisLuaRateLimiter.class);
        RotatingBloomFilterDeduplicator deduplicator = mock(RotatingBloomFilterDeduplicator.class);
        ConsistentHashRouter router = mock(ConsistentHashRouter.class);
        TelemetryPublisher publisher = mock(TelemetryPublisher.class);
        DlqPublisher dlqPublisher = mock(DlqPublisher.class);

        when(router.route(any(TelemetryEvent.class))).thenReturn(new RoutingDecision("raw.logs", 0));

        TelemetryIngestionProcessor processor = new TelemetryIngestionProcessor(
                rateLimiter,
                deduplicator,
                router,
                publisher,
                dlqPublisher
        );

        IngestionResult result = processor.ingest(List.of(new TelemetryEvent.LogTelemetryEvent(
                "",
                "billing",
                "prod",
                "event-2",
                "route-2",
                Instant.now(),
                TelemetryEvent.Severity.ERROR,
                "",
                Instant.now(),
                "",
                "",
                Map.of(),
                Map.of(),
                Map.of()
        )));

        ArgumentCaptor<DlqEnvelope> envelopeCaptor = ArgumentCaptor.forClass(DlqEnvelope.class);

        assertThat(result.rejected()).isEqualTo(1);
        assertThat(result.dlqRouted()).isEqualTo(1);
        verify(dlqPublisher).publish(envelopeCaptor.capture());
        assertThat(envelopeCaptor.getValue().signal()).isEqualTo(TelemetrySignal.LOG);
    }

    private TelemetryEvent validSpan() {
        return new TelemetryEvent.SpanTelemetryEvent(
                "tenant-a",
                "checkout",
                "prod",
                "event-1",
                "trace-1",
                Instant.now(),
                "trace-1",
                "span-1",
                "",
                "GET /checkout",
                Instant.now(),
                123L,
                TelemetryEvent.SpanKind.SERVER,
                TelemetryEvent.StatusCode.OK,
                "",
                Map.of(),
                Map.of(),
                Map.of()
        );
    }
}
