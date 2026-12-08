package com.nexus.audit;

/** One thing to record in the ledger. {@code payload} is the canonical JSON that gets hashed. */
public record AuditEvent(
        String tenantId,
        String aggregateType,
        String aggregateId,
        String action,
        String payload
) {
}
