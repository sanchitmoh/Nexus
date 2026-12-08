package com.nexus.chwriter.sink;

import static com.nexus.chwriter.sink.ClickHouseTraceWriter.epochNanos;

import com.nexus.shared.model.TelemetryEvent.LogTelemetryEvent;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Batch-inserts log records into {@code nexus.logs}. */
@Component
public class ClickHouseLogWriter {

    private static final String SQL = "INSERT INTO nexus.logs "
            + "(tenant_id, service_name, timestamp, severity, body, trace_id, span_id, attributes, resource_attrs) "
            + "VALUES (?, ?, fromUnixTimestamp64Nano(?), ?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;

    public ClickHouseLogWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void write(List<LogTelemetryEvent> logs) {
        jdbc.batchUpdate(SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                LogTelemetryEvent log = logs.get(i);
                ps.setString(1, log.tenantId());
                ps.setString(2, log.serviceName());
                ps.setLong(3, epochNanos(log.time()));
                ps.setString(4, log.severity().name());
                ps.setString(5, log.body());
                setNullable(ps, 6, log.traceId());
                setNullable(ps, 7, log.spanId());
                ps.setObject(8, log.attributes());
                ps.setObject(9, log.resourceAttributes());
            }

            @Override
            public int getBatchSize() {
                return logs.size();
            }
        });
    }

    private static void setNullable(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null || value.isBlank()) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }
}
