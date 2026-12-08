package com.nexus.alert.store;

import com.nexus.alert.domain.AlertDomainEvent;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Postgres adapter over the append-only {@code alert_events} table (Flyway V7).
 * Default (non-{@code inmemory}) profile.
 */
@Component
@Profile("!inmemory")
public class PostgresAlertEventStore implements AlertEventStore {

    private final JdbcTemplate jdbc;
    private final AlertJsonCodec codec;

    public PostgresAlertEventStore(JdbcTemplate jdbc, AlertJsonCodec codec) {
        this.jdbc = jdbc;
        this.codec = codec;
    }

    @Override
    public List<AlertDomainEvent> load(String alertId) {
        return jdbc.query(
                "SELECT event_type, payload FROM alert_events WHERE alert_id = ? ORDER BY version",
                (rs, i) -> codec.eventFromJson(rs.getString("event_type"), rs.getString("payload")),
                alertId);
    }

    @Override
    public List<List<AlertDomainEvent>> loadAll() {
        Map<String, List<AlertDomainEvent>> byAlert = new LinkedHashMap<>();
        jdbc.query(
                "SELECT alert_id, event_type, payload FROM alert_events ORDER BY alert_id, version",
                rs -> {
                    byAlert.computeIfAbsent(rs.getString("alert_id"), key -> new ArrayList<>())
                            .add(codec.eventFromJson(rs.getString("event_type"), rs.getString("payload")));
                });
        return new ArrayList<>(byAlert.values());
    }

    @Override
    public void append(String alertId, List<AlertDomainEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        Integer maxVersion = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version), 0) FROM alert_events WHERE alert_id = ?", Integer.class, alertId);
        int version = maxVersion == null ? 0 : maxVersion;
        String tenantId = resolveTenant(alertId, events);
        for (AlertDomainEvent event : events) {
            version++;
            // UNIQUE(alert_id, version) makes a concurrent append fail here; the command
            // handler re-folds and retries, giving optimistic concurrency on the stream.
            jdbc.update(
                    "INSERT INTO alert_events (alert_id, tenant_id, version, event_type, payload, occurred_at) "
                            + "VALUES (?, ?, ?, ?, ?::jsonb, ?)",
                    alertId,
                    tenantId,
                    version,
                    event.getClass().getSimpleName(),
                    codec.toJson(event),
                    Timestamp.from(event.occurredAt()));
        }
    }

    /**
     * tenant_id is NOT NULL but only the opening event carries it. Take it from an
     * AlertOpened in this batch, else from the existing stream, else a sentinel.
     */
    private String resolveTenant(String alertId, List<AlertDomainEvent> events) {
        for (AlertDomainEvent event : events) {
            if (event instanceof AlertDomainEvent.AlertOpened opened) {
                return opened.tenantId();
            }
        }
        List<String> existing = jdbc.query(
                "SELECT tenant_id FROM alert_events WHERE alert_id = ? LIMIT 1",
                (rs, i) -> rs.getString("tenant_id"),
                alertId);
        return existing.isEmpty() ? "unknown" : existing.get(0);
    }
}
