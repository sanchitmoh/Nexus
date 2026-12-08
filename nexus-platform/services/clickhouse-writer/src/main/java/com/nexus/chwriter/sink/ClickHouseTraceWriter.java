package com.nexus.chwriter.sink;

import com.nexus.shared.model.TelemetryEvent.SpanTelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.StatusCode;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Batch-inserts spans into {@code nexus.traces}. */
@Component
public class ClickHouseTraceWriter {

    private static final String SQL = "INSERT INTO nexus.traces "
            + "(tenant_id, trace_id, span_id, parent_span_id, service_name, operation_name, start_time, "
            + "duration_ns, status_code, error, sampling_decision, attributes, resource_attrs) "
            + "VALUES (?, ?, ?, ?, ?, ?, fromUnixTimestamp64Nano(?), ?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;

    public ClickHouseTraceWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void write(List<SpanTelemetryEvent> spans) {
        jdbc.batchUpdate(SQL, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                SpanTelemetryEvent span = spans.get(i);
                ps.setString(1, span.tenantId());
                ps.setString(2, span.traceId());
                ps.setString(3, span.spanId());
                if (span.parentSpanId() == null || span.parentSpanId().isBlank()) {
                    ps.setNull(4, Types.VARCHAR);
                } else {
                    ps.setString(4, span.parentSpanId());
                }
                ps.setString(5, span.serviceName());
                ps.setString(6, span.operationName());
                ps.setLong(7, epochNanos(span.startTime()));
                ps.setLong(8, span.durationNanos());
                ps.setInt(9, span.statusCode().ordinal());
                ps.setInt(10, span.statusCode() == StatusCode.ERROR ? 1 : 0);
                ps.setString(11, span.tags().getOrDefault("sampling_decision", "SAMPLED"));
                ps.setObject(12, span.attributes());
                ps.setObject(13, span.resourceAttributes());
            }

            @Override
            public int getBatchSize() {
                return spans.size();
            }
        });
    }

    static long epochNanos(Instant instant) {
        return Math.multiplyExact(instant.getEpochSecond(), 1_000_000_000L) + instant.getNano();
    }
}
