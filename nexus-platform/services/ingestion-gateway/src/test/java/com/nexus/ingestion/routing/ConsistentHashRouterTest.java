package com.nexus.ingestion.routing;

import com.nexus.ingestion.config.NexusIngestionProperties;
import com.nexus.shared.model.TelemetryEvent;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConsistentHashRouterTest {

    @Test
    void routesSameTelemetryKeyToSamePartition() {
        ConsistentHashRouter router = new ConsistentHashRouter(new NexusIngestionProperties());
        TelemetryEvent event = new TelemetryEvent.SpanTelemetryEvent(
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
                1_000L,
                TelemetryEvent.SpanKind.SERVER,
                TelemetryEvent.StatusCode.OK,
                "",
                Map.of(),
                Map.of(),
                Map.of()
        );

        RoutingDecision first = router.route(event);
        RoutingDecision second = router.route(event);

        assertThat(first.topic()).isEqualTo("raw.traces");
        assertThat(second.partition()).isEqualTo(first.partition());
    }
}
