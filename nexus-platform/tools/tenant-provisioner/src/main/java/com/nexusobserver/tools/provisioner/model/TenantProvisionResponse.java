package com.nexusobserver.tools.provisioner.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * Response model for tenant provisioning operations.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantProvisionResponse {

    private String tenantId;
    private ProvisioningStatus status;
    private Map<String, SystemResource> resources;
    private Instant provisionedAt;
    private String errorMessage;
    private Long durationMs;

    public enum ProvisioningStatus {
        PROVISIONING,
        PROVISIONED,
        FAILED,
        ROLLED_BACK
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SystemResource {
        private String resourceType;
        private String resourceId;
        private ResourceStatus status;
        private String detail;
        private String errorMessage;
    }

    public enum ResourceStatus {
        CREATED,
        ALREADY_EXISTS,
        FAILED,
        ROLLED_BACK
    }
}
