package com.nexus.audit;

import com.nexus.audit.port.AuditPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * REST API for audit trail verification and queries.
 *
 * <p>Endpoints:
 * <ul>
 *   <li>{@code GET /api/v1/audit/verify?tenant=X} - Verify hash-chain integrity</li>
 *   <li>{@code GET /api/v1/audit/backend} - Get active backend type (postgres/fabric)</li>
 * </ul>
 */
@RestController
public class AuditController {

    private static final Logger log = LoggerFactory.getLogger(AuditController.class);

    private final AuditPort auditPort;

    public AuditController(AuditPort auditPort) {
        this.auditPort = auditPort;
    }

    /**
     * Verify audit chain integrity for a tenant.
     *
     * <p>This endpoint works for both PostgreSQL and Fabric backends via the port interface.
     * - PostgreSQL: Recalculates all chain hashes and validates against stored values
     * - Fabric: Queries blockchain for tamper-evidence guarantees
     *
     * @param tenant the tenant ID to verify
     * @return verification result with integrity status
     */
    @GetMapping("/api/v1/audit/verify")
    public Map<String, Object> verify(@RequestParam String tenant) {
        log.info("Verifying audit chain for tenant={} using backend={}", tenant, auditPort.getBackendType());

        long startTime = System.currentTimeMillis();
        boolean intact = auditPort.verify(tenant);
        long duration = System.currentTimeMillis() - startTime;

        log.info("Audit verification completed: tenant={}, intact={}, duration={}ms", 
                 tenant, intact, duration);

        return Map.of(
            "tenant", tenant,
            "intact", intact,
            "backend", auditPort.getBackendType(),
            "verifiedAt", Instant.now().toString(),
            "durationMs", duration
        );
    }

    /**
     * Get active audit backend type.
     *
     * @return backend information
     */
    @GetMapping("/api/v1/audit/backend")
    public Map<String, Object> getBackend() {
        return Map.of(
            "backend", auditPort.getBackendType(),
            "description", getBackendDescription()
        );
    }

    private String getBackendDescription() {
        return switch (auditPort.getBackendType()) {
            case "postgres" -> "PostgreSQL append-only hash-chain ledger";
            case "fabric" -> "Hyperledger Fabric distributed blockchain";
            default -> "Unknown backend";
        };
    }
}
