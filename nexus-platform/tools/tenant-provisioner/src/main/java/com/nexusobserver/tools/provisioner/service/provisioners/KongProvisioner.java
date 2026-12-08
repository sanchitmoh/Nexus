package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Map;
import java.util.UUID;

/**
 * Provisions Kong consumer and API keys for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KongProvisioner {

    private final WebClient.Builder webClientBuilder;

    @Value("${kong.admin.url:http://localhost:8001}")
    private String kongAdminUrl;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();

        log.info("Provisioning Kong consumer for tenant_id={}", tenantId);

        try {
            var webClient = webClientBuilder.baseUrl(kongAdminUrl).build();

            // Create consumer
            var consumerRequest = Map.of(
                "username", tenantId,
                "custom_id", tenantId
            );

            var consumerResponse = webClient.post()
                    .uri("/consumers")
                    .bodyValue(consumerRequest)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            // Create API key for consumer
            var apiKey = UUID.randomUUID().toString();
            var keyRequest = Map.of("key", apiKey);

            webClient.post()
                    .uri("/consumers/{username}/key-auth", tenantId)
                    .bodyValue(keyRequest)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            log.info("Created Kong consumer and API key for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("kong_consumer")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail(String.format("Consumer: %s, API key generated (store in secrets)", tenantId))
                    .build();

        } catch (Exception e) {
            log.warn("Kong provisioning failed (may not be critical) for tenant_id={}: {}", tenantId, e.getMessage());
            
            // Kong is optional in some deployments
            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("kong_consumer")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.ALREADY_EXISTS)
                    .detail("Skipped or already exists")
                    .build();
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        log.info("Deprovisioning Kong consumer for tenant_id={}", tenantId);

        try {
            var webClient = webClientBuilder.baseUrl(kongAdminUrl).build();

            webClient.delete()
                    .uri("/consumers/{username}", tenantId)
                    .retrieve()
                    .bodyToMono(Void.class)
                    .block();

            log.info("Deleted Kong consumer for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("kong_consumer")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail("Consumer and credentials deleted")
                    .build();

        } catch (Exception e) {
            log.error("Kong deprovisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to deprovision Kong consumer", e);
        }
    }

    public boolean validate(String tenantId) {
        try {
            var webClient = webClientBuilder.baseUrl(kongAdminUrl).build();

            var response = webClient.get()
                    .uri("/consumers/{username}", tenantId)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            return response != null && response.containsKey("id");

        } catch (Exception e) {
            log.error("Kong validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
