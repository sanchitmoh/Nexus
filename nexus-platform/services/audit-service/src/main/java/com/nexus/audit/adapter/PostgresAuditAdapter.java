package com.nexus.audit.adapter;

import com.nexus.audit.AuditEvent;
import com.nexus.audit.AuditLedger;
import com.nexus.audit.port.AuditPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * PostgreSQL hash-chain implementation of audit storage.
 * This is the default adapter, using append-only ledger with SHA-256 chaining.
 */
@Component
@ConditionalOnProperty(name = "nexus.audit.backend", havingValue = "postgres", matchIfMissing = true)
public class PostgresAuditAdapter implements AuditPort {

    private final AuditLedger ledger;

    public PostgresAuditAdapter(AuditLedger ledger) {
        this.ledger = ledger;
    }

    @Override
    public String append(AuditEvent event) {
        return ledger.append(event);
    }

    @Override
    public boolean verify(String tenantId) {
        return ledger.verify(tenantId);
    }

    @Override
    public String getBackendType() {
        return "postgres";
    }
}
