package com.nexus.chwriter.sink;

import com.nexus.shared.model.TelemetryEvent.MetricTelemetryEvent;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Batch-inserts metric points into {@code nexus.metrics}. */
@Component
public class ClickHouseMetricWriter {

    private static final String SQL = "INSERT INTO nexus.metrics "
            + "(tenant_id, metric_name, timestamp, value, metric_type, labels, exemplar_trace_id) "
            + "VALUES (?, ?, fromUnixTimestamp64Milli(?), ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;

    public ClickHouseMetricWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void write(List<MetricTelemetryEvent> metrics) {
        jdbc.batchUpdate(SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                MetricTelemetryEvent metric = metrics.get(i);
                ps.setString(1, metric.tenantId());
                ps.setString(2, metric.metricName());
                ps.setLong(3, metric.time().toEpochMilli());
                ps.setDouble(4, metric.value());
                // ClickHouse Enum8 column accepts the enum's string name.
                ps.setString(5, metric.metricType().name().toLowerCase(Locale.ROOT));
                ps.setObject(6, metric.labels());
                if (metric.exemplarTraceId() == null || metric.exemplarTraceId().isBlank()) {
                    ps.setNull(7, Types.VARCHAR);
                } else {
                    ps.setString(7, metric.exemplarTraceId());
                }
            }

            @Override
            public int getBatchSize() {
                return metrics.size();
            }
        });
    }
}
