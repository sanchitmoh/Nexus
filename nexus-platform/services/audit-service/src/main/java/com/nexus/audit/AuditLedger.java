package com.nexus.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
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
    private final ObjectMapper objectMapper;

    public AuditLedger(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.objectMapper = new ObjectMapper();
        // Configure to match PostgreSQL JSONB canonical form: sorted keys, no extra whitespace
        this.objectMapper.configure(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    public String append(AuditEvent event) {
        return tx.execute(status -> appendInTransaction(event));
    }

    private String appendInTransaction(AuditEvent event) {
        UUID tenantUuid = toUuid(event.tenantId());
        ensureTenant(tenantUuid, event.tenantId());
        // Acquire advisory lock for this tenant using numeric hash
        // pg_advisory_xact_lock is void; use execute() not update() for SELECT statements
        long lockKey = Math.abs((long) event.tenantId().hashCode());
        jdbc.execute("SELECT pg_advisory_xact_lock(" + lockKey + ")");

        String prevHash = latestChainHash(tenantUuid);
        // Normalize JSON before hashing to match PostgreSQL JSONB canonical form
        String canonicalPayload = canonicalizeJson(event.payload());
        String payloadHash = Hashing.sha256Hex(canonicalPayload);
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
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (!row.prevHash.equals(expectedPrev)) {
                System.err.println("❌ Row " + i + " prev_hash mismatch:");
                System.err.println("   Expected: " + expectedPrev);
                System.err.println("   Actual:   " + row.prevHash);
                return false;
            }
            // PostgreSQL returns JSONB in canonical form, hash it directly
            String computedPayloadHash = Hashing.sha256Hex(row.payload);
            if (!computedPayloadHash.equals(row.payloadHash)) {
                System.err.println("❌ Row " + i + " payload_hash mismatch:");
                System.err.println("   Payload:  " + row.payload);
                System.err.println("   Expected: " + computedPayloadHash);
                System.err.println("   Actual:   " + row.payloadHash);
                return false;
            }
            String computedChainHash = Hashing.chainHash(row.prevHash, row.payloadHash);
            if (!computedChainHash.equals(row.chainHash)) {
                System.err.println("❌ Row " + i + " chain_hash mismatch:");
                System.err.println("   prevHash:     " + row.prevHash);
                System.err.println("   payloadHash:  " + row.payloadHash);
                System.err.println("   Expected:     " + computedChainHash);
                System.err.println("   Actual:       " + row.chainHash);
                return false;
            }
            expectedPrev = row.chainHash;
        }
        System.out.println("✅ Verified " + rows.size() + " rows for tenant " + tenantId);
        return true;
    }

    /**
     * Canonicalize JSON to match PostgreSQL JSONB format: sorted keys, minimal whitespace.
     * This ensures the hash computed during append() matches the hash computed during verify().
     */
    private String canonicalizeJson(String json) {
        try {
            Object parsed = objectMapper.readValue(json, Object.class);
            return objectMapper.writeValueAsString(parsed);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid JSON payload", e);
        }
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
