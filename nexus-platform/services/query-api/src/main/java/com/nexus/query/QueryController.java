package com.nexus.query;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tenant-scoped reads. Tenant comes from the X-Tenant-Id header (the seam auth fills in Phase 6). */
@RestController
public class QueryController {

    private final JdbcTemplate clickHouse;
    private final JdbcTemplate postgres;

    public QueryController(JdbcTemplate clickHouseJdbc, JdbcTemplate postgresJdbc) {
        this.clickHouse = clickHouseJdbc;
        this.postgres = postgresJdbc;
    }

    @GetMapping("/api/v1/traces")
    public List<Map<String, Object>> traces(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestParam(required = false) String service,
            @RequestParam(defaultValue = "100") int limit) {
        String sql = "SELECT tenant_id, trace_id, span_id, service_name, operation_name, "
                + "toString(start_time) AS start_time, duration_ns, status_code, error "
                + "FROM nexus.traces WHERE tenant_id = ?"
                + (service == null ? "" : " AND service_name = ?")
                + " ORDER BY start_time DESC LIMIT ?";
        Object[] args = service == null
                ? new Object[]{tenant, clamp(limit)}
                : new Object[]{tenant, service, clamp(limit)};
        return clickHouse.queryForList(sql, args);
    }

    @GetMapping("/api/v1/incidents")
    public List<Map<String, Object>> incidents(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestParam(defaultValue = "100") int limit) {
        // Filter on the original tenant string kept in detail JSONB, not the derived UUID column.
        return postgres.queryForList(
                "SELECT incident_id::text AS incident_id, severity, state, title, summary, opened_at "
                        + "FROM incidents WHERE detail->>'tenantId' = ? ORDER BY opened_at DESC LIMIT ?",
                tenant, clamp(limit));
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(limit, 1000));
    }
}
