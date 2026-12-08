package com.nexus.alert.store;

import com.nexus.alert.domain.AlertState;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Postgres adapter over {@code alert_snapshots} (Flyway V8). {@code loadOpen()} rides the
 * partial index on {@code state->>'status'} so open-alert reads never fold the full log.
 */
@Component
@Profile("!inmemory")
public class PostgresAlertSnapshotStore implements AlertSnapshotStore {

    private final JdbcTemplate jdbc;
    private final AlertJsonCodec codec;

    public PostgresAlertSnapshotStore(JdbcTemplate jdbc, AlertJsonCodec codec) {
        this.jdbc = jdbc;
        this.codec = codec;
    }

    @Override
    public Optional<AlertState> load(String alertId) {
        return jdbc.query(
                        "SELECT state FROM alert_snapshots WHERE alert_id = ?",
                        (rs, i) -> codec.stateFromJson(rs.getString("state")),
                        alertId)
                .stream()
                .findFirst();
    }

    @Override
    public List<AlertState> loadOpen(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        return jdbc.query(
                "SELECT state FROM alert_snapshots WHERE tenant_id = ? AND state->>'status' IN ('OPEN', 'ACKNOWLEDGED')",
                (rs, i) -> codec.stateFromJson(rs.getString("state")),
                tenantId);
    }

    @Override
    public List<AlertState> loadAllOpenForSystemUse() {
        return jdbc.query(
                "SELECT state FROM alert_snapshots WHERE state->>'status' IN ('OPEN', 'ACKNOWLEDGED')",
                (rs, i) -> codec.stateFromJson(rs.getString("state")));
    }

    @Override
    public void upsert(AlertState state, int version) {
        jdbc.update(
                "INSERT INTO alert_snapshots (alert_id, tenant_id, version, state, updated_at) "
                        + "VALUES (?, ?, ?, ?::jsonb, NOW()) "
                        + "ON CONFLICT (alert_id) DO UPDATE SET "
                        + "tenant_id = EXCLUDED.tenant_id, version = EXCLUDED.version, "
                        + "state = EXCLUDED.state, updated_at = NOW()",
                state.alertId(),
                state.tenantId(),
                version,
                codec.toJson(state));
    }
}
