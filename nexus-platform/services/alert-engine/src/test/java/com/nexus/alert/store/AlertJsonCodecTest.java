package com.nexus.alert.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.alert.correlation.IncidentEvent;
import com.nexus.alert.domain.AlertDomainEvent;
import com.nexus.alert.domain.AlertSeverity;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.domain.AlertStatus;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlertJsonCodecTest {

    private final AlertJsonCodec codec = new AlertJsonCodec();

    @Test
    void roundTripsAlertOpenedThroughEventTypeDiscriminator() {
        AlertDomainEvent.AlertOpened opened = new AlertDomainEvent.AlertOpened(
                "alert-1", "tenant-a", "checkout", "rk-1", AlertSeverity.CRITICAL,
                "z-score breach", 0.97, 4, "evt-1",
                List.of("checkout", "payments"), List.of(0.1, 0.2), Instant.parse("2026-07-05T10:15:30Z"));

        AlertDomainEvent decoded = codec.eventFromJson("AlertOpened", codec.toJson(opened));

        assertThat(decoded).isEqualTo(opened);
    }

    @Test
    void roundTripsAcknowledgedEvent() {
        AlertDomainEvent.AlertAcknowledged ack =
                new AlertDomainEvent.AlertAcknowledged("alert-1", "ops", Instant.parse("2026-07-05T10:20:00Z"));

        assertThat(codec.eventFromJson("AlertAcknowledged", codec.toJson(ack))).isEqualTo(ack);
    }

    @Test
    void roundTripsAlertState() {
        AlertState state = new AlertState(
                "alert-1", "tenant-a", "checkout", "rk-1", AlertSeverity.ERROR, AlertStatus.ACKNOWLEDGED,
                "reason", 0.8, 2, "evt-1", "incident-1",
                List.of("checkout"), List.of(0.3), Instant.parse("2026-07-05T10:00:00Z"),
                Instant.parse("2026-07-05T10:05:00Z"));

        assertThat(codec.stateFromJson(codec.toJson(state))).isEqualTo(state);
    }

    @Test
    void roundTripsIncidentEvent() {
        IncidentEvent incident = new IncidentEvent(
                "incident-1", "tenant-a", "checkout",
                List.of("alert-1", "alert-2"), List.of("checkout", "payments"),
                0.95, Instant.parse("2026-07-05T10:30:00Z"), "correlated 2 alerts");

        assertThat(codec.incidentFromJson(codec.toJson(incident))).isEqualTo(incident);
    }

    @Test
    void rejectsUnknownEventType() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> codec.eventFromJson("Nope", "{}"));
    }
}
