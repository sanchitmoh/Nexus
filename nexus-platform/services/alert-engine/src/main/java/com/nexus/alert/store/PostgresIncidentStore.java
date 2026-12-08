package com.nexus.alert.store;

import com.nexus.alert.correlation.IncidentEvent;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Postgres adapter over the shared {@code incidents} table (Flyway V3), with the full
 * {@link IncidentEvent} kept in the {@code detail} JSONB column (Flyway V9) so the source
 * aggregate reconstructs losslessly while the normalised columns serve cross-service SQL.
 *
 * <p>Impedance bridge: {@code incidents} uses UUID PKs and a NOT NULL tenant FK, but
 * {@link IncidentEvent} carries free-form string ids. Ids are mapped to stable UUIDs and
 * the referenced tenant row is ensured idempotently. This provisioning is a Phase-1
 * pragmatic bridge — real tenant/service provisioning belongs upstream.
 */
@Component
@Profile("!inmemory")
public class PostgresIncidentStore implements IncidentStore {

    private final JdbcTemplate jdbc;
    private final AlertJsonCodec codec;

    public PostgresIncidentStore(JdbcTemplate jdbc, AlertJsonCodec codec) {
        this.jdbc = jdbc;
        this.codec = codec;
    }

    @Override
    public void save(IncidentEvent incident) {
        UUID tenantUuid = toUuid(incident.tenantId());
        ensureTenant(tenantUuid, incident.tenantId());
        UUID serviceUuid = lookupService(tenantUuid, incident.primaryService());
        jdbc.update(
                "INSERT INTO incidents (incident_id, tenant_id, service_id, severity, state, title, summary, opened_at, detail) "
                        + "VALUES (?, ?, ?, ?, 'OPEN', ?, ?, ?, ?::jsonb) "
                        + "ON CONFLICT (incident_id) DO UPDATE SET "
                        + "severity = EXCLUDED.severity, service_id = EXCLUDED.service_id, "
                        + "summary = EXCLUDED.summary, detail = EXCLUDED.detail",
                toUuid(incident.incidentId()),
                tenantUuid,
                serviceUuid,
                severityBand(incident.maxScore()),
                title(incident),
                incident.reason(),
                Timestamp.from(incident.openedAt()),
                codec.toJson(incident));
    }

    @Override
    public List<IncidentEvent> findByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        UUID tenantUuid = toUuid(tenantId);
        return jdbc.query(
                "SELECT detail FROM incidents WHERE (tenant_id = ? OR detail->>'tenantId' = ?) AND detail IS NOT NULL ORDER BY opened_at DESC",
                (rs, i) -> codec.incidentFromJson(rs.getString("detail")),
                tenantUuid,
                tenantId);
    }

    private void ensureTenant(UUID tenantUuid, String tenantKey) {
        jdbc.update(
                "INSERT INTO tenants (tenant_id, tenant_key, display_name) VALUES (?, ?, ?) "
                        + "ON CONFLICT (tenant_id) DO NOTHING",
                tenantUuid,
                truncate(tenantKey, 64),
                truncate(tenantKey, 128));
    }

    private UUID lookupService(UUID tenantUuid, String serviceName) {
        if (serviceName == null || serviceName.isBlank()) {
            return null;
        }
        List<UUID> ids = jdbc.query(
                "SELECT service_id FROM services WHERE tenant_id = ? AND service_name = ? LIMIT 1",
                (rs, i) -> rs.getObject("service_id", UUID.class),
                tenantUuid,
                serviceName);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static String title(IncidentEvent incident) {
        String primary = incident.primaryService() == null ? "unknown service" : incident.primaryService();
        return truncate("Incident: " + primary, 255);
    }

    private static String severityBand(double score) {
        if (score >= 0.9) {
            return "CRITICAL";
        }
        if (score >= 0.7) {
            return "HIGH";
        }
        if (score >= 0.5) {
            return "MEDIUM";
        }
        return "LOW";
    }

    /** Parse a UUID string, or derive a stable one from arbitrary text. */
    private static UUID toUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException notAUuid) {
            return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
