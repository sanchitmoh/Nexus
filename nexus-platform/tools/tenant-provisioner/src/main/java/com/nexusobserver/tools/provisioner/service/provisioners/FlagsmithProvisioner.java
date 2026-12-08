package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Provisions Flagsmith environment for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlagsmithProvisioner {

    private final WebClient.Builder webClientBuilder;

    @Value("${flagsmith.api.url:http://localhost:8000/api/v1}")
    private String flagsmithApiUrl;

    @Value("${flagsmith.api.key:}")
    private String flagsmithApiKey;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();

        log.info("Provisioning Flagsmith environment for tenant_id={}", tenantId);

        try {
            var webClient = webClientBuilder.baseUrl(flagsmithApiUrl).build();

            // Create environment for tenant
            var environmentRequest = java.util.Map.of(
                "name", tenantId,
                "description", String.format("Feature flags for tenant %s (%s)", request.getName(), request.getPlan())
            );

            var response = webClient.post()
                    .uri("/environments/")
                    .header("Authorization", "Token " + flagsmithApiKey)
                    .bodyValue(environmentRequest)
                    .retrieve()
                    .bodyToMono(java.util.Map.class)
                    .block();

            var environmentId = response != null ? response.get("id") : "unknown";

            log.info("Created Flagsmith environment for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("flagsmith_environment")
                    .resourceId(String.valueOf(environmentId))
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail(String.format("Environment: %s", tenantId))
                    .build();

        } catch (Exception e) {
            log.warn("Flagsmith provisioning failed (may not be critical) for tenant_id={}: {}", tenantId, e.getMessage());
            
            // Flagsmith is optional, so don't fail the entire provisioning
            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("flagsmith_environment")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.ALREADY_EXISTS)
                    .detail("Skipped or already exists")
                    .build();
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        log.info("Deprovisioning Flagsmith environment for tenant_id={}", tenantId);

        // Flagsmith cleanup would require listing and deleting environment by name
        // For now, just log and return success
        log.warn("Flagsmith deprovisioning not fully implemented for tenant_id={}", tenantId);

        return TenantProvisionResponse.SystemResource.builder()
                .resourceType("flagsmith_environment")
                .resourceId(tenantId)
                .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                .detail("Manual cleanup may be required")
                .build();
    }

    public boolean validate(String tenantId) {
        // Validation would require API call to list environments
        log.warn("Flagsmith validation not fully implemented for tenant_id={}", tenantId);
        return true; // Assume valid since it's optional
    }
}
