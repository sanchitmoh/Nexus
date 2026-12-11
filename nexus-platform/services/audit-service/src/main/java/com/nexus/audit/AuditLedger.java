package com.nexus.audit;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Appends to and verifies the hash-chained {@code audit_ledger} (Flyway V6).
 *
 * <p>The chain requires a strict per-tenant order: each entry's {@code prev_hash} is the previous
 * entry's {@code chain_hash}. Concurrent appends for one tenant would race on "read latest → insert".
 * Each append runs in one transaction holding a Postgres advisory lock keyed on the tenant, which
 * serialises appends per tenant without blocking other tenants; the lock releases on commit. The
 * {@link TransactionTemplate} is used explicitly (not {@code @Transactional}) so the boundary holds
 * whether the bean is proxied or constructed directly.
 */
@Repository
public class AuditLedger {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public AuditLedger(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    public String append(AuditEvent event) {
        return tx.execute(status -> appendInTransaction(event));
    }

    private String appendInTransaction(AuditEvent event) {
        UUID tenantUuid = toUuid(event.tenantId());
        ensureTenant(tenantUuid, event.tenantId());
        // Use numeric hash of tenant ID as advisory lock key
        long lockKey = Math.abs((long) event.tenantId().hashCode());
        // pg_advisory_xact_lock returns void; execute using ConnectionCallback
        jdbc.execute((ConnectionCallback<Void>) conn -> {
            try (var ps = conn.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
                ps.setLong(1, lockKey);
                ps.execute();
            }
            return null;
        });

        String prevHash = latestChainHash(tenantUuid);
        String payloadHash = Hashing.sha256Hex(event.payload());
        String chainHash = Hashing.chainHash(prevHash, payloadHash);

        jdbc.update(
                "INSERT INTO audit_ledger (tenant_id, aggregate_type, aggregate_id, action, payload, "
                        + "payload_hash, prev_hash, chain_hash) VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?)",
                tenantUuid,
                event.aggregateType(),
                event.aggregateId() == null ? null : toUuid(event.aggregateId()),
                event.action(),
                event.payload(),
                payloadHash,
                prevHash,
                chainHash);
        return chainHash;
    }

    /** Recomputes the tenant's chain from scratch; returns true if every link is intact. */
    public boolean verify(String tenantId) {
        List<Row> rows = jdbc.query(
                "SELECT payload, payload_hash, prev_hash, chain_hash FROM audit_ledger "
                        + "WHERE tenant_id = ? ORDER BY audit_event_id",
                (rs, i) -> new Row(rs.getString("payload"), rs.getString("payload_hash"),
                        rs.getString("prev_hash"), rs.getString("chain_hash")),
                toUuid(tenantId));

        String expectedPrev = Hashing.GENESIS;
        for (Row row : rows) {
            if (!row.prevHash.equals(expectedPrev)) {
                return false;
            }
            if (!Hashing.sha256Hex(row.payload).equals(row.payloadHash)) {
                return false;
            }
            if (!Hashing.chainHash(row.prevHash, row.payloadHash).equals(row.chainHash)) {
                return false;
            }
            expectedPrev = row.chainHash;
        }
        return true;
    }

    private String latestChainHash(UUID tenantUuid) {
        List<String> latest = jdbc.query(
                "SELECT chain_hash FROM audit_ledger WHERE tenant_id = ? ORDER BY audit_event_id DESC LIMIT 1",
                (rs, i) -> rs.getString("chain_hash"),
                tenantUuid);
        return latest.isEmpty() ? Hashing.GENESIS : latest.get(0);
    }

    private void ensureTenant(UUID tenantUuid, String tenantKey) {
        jdbc.update(
                "INSERT INTO tenants (tenant_id, tenant_key, display_name) VALUES (?, ?, ?) "
                        + "ON CONFLICT (tenant_id) DO NOTHING",
                tenantUuid, truncate(tenantKey, 64), truncate(tenantKey, 128));
    }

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

    private record Row(String payload, String payloadHash, String prevHash, String chainHash) {
    }
}
