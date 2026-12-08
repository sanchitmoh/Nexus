package com.nexus.chwriter.sink;

import com.nexus.chwriter.model.AlertEventRecord;
import com.nexus.chwriter.model.AlertSeverity;
import com.nexus.chwriter.model.AlertStatus;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Batch-inserts alerts into {@code nexus.alerts}. */
@Component
public class ClickHouseAlertWriter {

    private static final String SQL = "INSERT INTO nexus.alerts "
            + "(alert_id, incident_id, tenant_id, service_id, severity, severity_score, "
            + "blast_radius, state, created_at, resolved_at, root_cause, runbook_url, audit_tx_id) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, fromUnixTimestamp64Milli(?), fromUnixTimestamp64Milli(?), ?, ?, ?)";

    private final JdbcTemplate jdbc;

    public ClickHouseAlertWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void write(List<AlertEventRecord> alerts) {
        jdbc.batchUpdate(SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                AlertEventRecord alert = alerts.get(i);
                ps.setObject(1, UUID.fromString(alert.alertId()));
                // incident_id is Nullable - set to null for now
                ps.setNull(2, Types.VARCHAR);
                ps.setString(3, alert.tenantId());
                ps.setString(4, alert.serviceName());
                // Map AlertSeverity enum to ClickHouse Enum8 string
                ps.setString(5, mapSeverity(alert.severity()));
                ps.setFloat(6, (float) alert.score());
                ps.setInt(7, alert.blastRadius());
                // Map AlertStatus enum to ClickHouse Enum8 string
                ps.setString(8, mapStatus(alert.status()));
                ps.setLong(9, alert.emittedAt().toEpochMilli());
                // resolved_at is Nullable - only set when a distinct resolution timestamp is available.
                // emittedAt is the alert creation time and must not be reused as resolved_at,
                // since that would make created_at == resolved_at for every RESOLVED alert.
                // AlertEventRecord carries no separate resolvedAt field, so set null for now.
                ps.setNull(10, Types.BIGINT);
                // root_cause is optional
                setNullable(ps, 11, alert.reason());
                // runbook_url - not in AlertEventRecord, set to null
                ps.setNull(12, Types.VARCHAR);
                // audit_tx_id - not in AlertEventRecord, set to null
                ps.setNull(13, Types.VARCHAR);
            }

            @Override
            public int getBatchSize() {
                return alerts.size();
            }
        });
    }

    private static String mapSeverity(AlertSeverity severity) {
        // ClickHouse Enum8: 'critical' = 1, 'high' = 2, 'medium' = 3, 'low' = 4
        // AlertSeverity: INFO(1), WARNING(2), ERROR(3), CRITICAL(4)
        return switch (severity) {
            case CRITICAL -> "critical";
            case ERROR -> "high";
            case WARNING -> "medium";
            case INFO -> "low";
        };
    }

    private static String mapStatus(AlertStatus status) {
        // ClickHouse Enum8: 'open' = 1, 'acknowledged' = 2, 'resolved' = 3, 'suppressed' = 4, 'correlated' = 5
        // AlertStatus: OPEN, ACKNOWLEDGED, SUPPRESSED, RESOLVED
        return status.name().toLowerCase(Locale.ROOT);
    }

    private static void setNullable(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null || value.isBlank()) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }
}
