package com.nexus.alert.correlation;

import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationEngineTest {

    @Test
    void clustersAlertsByBlastRadiusAndEmbeddingSimilarity() {
        Instant now = Instant.parse("2026-06-05T00:00:00Z");
        CorrelationEngine engine = new CorrelationEngine();

        List<IncidentEvent> incidents = engine.correlate(List.of(
                alert("alert-1", "checkout", List.of("checkout", "payments"), List.of(0.99d, 0.01d), now),
                alert("alert-2", "payments", List.of("payments"), List.of(0.98d, 0.02d), now),
                alert("alert-3", "search", List.of("search"), List.of(0.01d, 0.99d), now)
        ), now);

        assertThat(incidents).hasSize(1);
        assertThat(incidents.getFirst().alertIds()).containsExactly("alert-1", "alert-2");
        assertThat(incidents.getFirst().affectedServices()).contains("checkout", "payments");
    }

    private AlertState alert(String id, String service, List<String> services, List<Double> embedding, Instant openedAt) {
        return new AlertState(
                id,
                "tenant-a",
                service,
                id,
                AlertSeverity.ERROR,
                AlertStatus.OPEN,
                "test",
                5.0d,
                services.size(),
                "event-" + id,
                "",
                services,
                embedding,
                openedAt,
                openedAt
        );
    }
}
