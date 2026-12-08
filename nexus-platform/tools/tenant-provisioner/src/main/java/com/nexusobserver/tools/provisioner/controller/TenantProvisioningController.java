package com.nexusobserver.tools.provisioner.controller;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import com.nexusobserver.tools.provisioner.service.ProvisioningOrchestrator;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST API for tenant provisioning operations.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/tenants")
@RequiredArgsConstructor
public class TenantProvisioningController {

    private final ProvisioningOrchestrator orchestrator;

    /**
     * Provision a new tenant across all systems.
     */
    @PostMapping
    public ResponseEntity<TenantProvisionResponse> provisionTenant(
            @Valid @RequestBody TenantProvisionRequest request) {
        
        log.info("Received provisioning request for tenant_id={}", request.getTenantId());

        var response = orchestrator.provisionTenant(request);

        var status = response.getStatus() == TenantProvisionResponse.ProvisioningStatus.PROVISIONED
                ? HttpStatus.CREATED
                : HttpStatus.INTERNAL_SERVER_ERROR;

        return ResponseEntity.status(status).body(response);
    }

    /**
     * Deprovision tenant resources.
     */
    @DeleteMapping("/{tenantId}")
    public ResponseEntity<TenantProvisionResponse> deprovisionTenant(
            @PathVariable String tenantId,
            @RequestParam(required = false, defaultValue = "false") boolean confirm) {

        if (!confirm) {
            return ResponseEntity.badRequest().body(
                    TenantProvisionResponse.builder()
                            .tenantId(tenantId)
                            .status(TenantProvisionResponse.ProvisioningStatus.FAILED)
                            .errorMessage("Deprovisioning requires confirm=true parameter")
                            .build()
            );
        }

        log.info("Received deprovisioning request for tenant_id={}", tenantId);

        var response = orchestrator.deprovisionTenant(tenantId);

        return ResponseEntity.ok(response);
    }

    /**
     * Validate tenant resources across all systems.
     */
    @GetMapping("/{tenantId}/validate")
    public ResponseEntity<Map<String, Boolean>> validateTenant(@PathVariable String tenantId) {
        log.info("Received validation request for tenant_id={}", tenantId);

        var validation = orchestrator.validateTenant(tenantId);

        return ResponseEntity.ok(validation);
    }

    /**
     * Health check endpoint.
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "tenant-provisioner"
        ));
    }
}
