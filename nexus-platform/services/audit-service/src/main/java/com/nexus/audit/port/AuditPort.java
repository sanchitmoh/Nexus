package com.nexus.audit.port;

import com.nexus.audit.AuditEvent;

/**
 * Port interface for audit backend implementations.
 * Enables switching between PostgreSQL hash-chain and Hyperledger Fabric via OpenFeature.
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@code PostgresAuditAdapter} - Default PostgreSQL hash-chain (in-memory graph)</li>
 *   <li>{@code FabricAuditAdapter} - Hyperledger Fabric blockchain adapter</li>
 * </ul>
 */
public interface AuditPort {

    /**
     * Append an audit event to the ledger.
     *
     * @param event the event to record
     * @return the chain hash of the appended entry
     */
    String append(AuditEvent event);

    /**
     * Verify the integrity of the audit chain for a given tenant.
     *
     * @param tenantId the tenant to verify
     * @return true if the chain is intact, false if tampered
     */
    boolean verify(String tenantId);

    /**
     * Get backend type identifier.
     *
     * @return backend name (e.g., "postgres", "fabric")
     */
    String getBackendType();
}
