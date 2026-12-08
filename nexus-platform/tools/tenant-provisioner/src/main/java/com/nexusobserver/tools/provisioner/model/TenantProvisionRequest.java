package com.nexusobserver.tools.provisioner.model;

import jakarta.validation.constraints.*;
import lombok.Data;

import java.util.Map;

/**
 * Request model for tenant provisioning.
 */
@Data
public class TenantProvisionRequest {

    @NotBlank(message = "Tenant ID is required")
    @Pattern(regexp = "^[a-z][a-z0-9-]{2,62}$", message = "Tenant ID must be lowercase alphanumeric with dashes, 3-63 chars")
    private String tenantId;

    @NotBlank(message = "Tenant name is required")
    @Size(min = 1, max = 255)
    private String name;

    @NotNull(message = "Plan is required")
    private Plan plan;

    private TenantConfig config;

    public enum Plan {
        FREE,
        PRO,
        ENTERPRISE
    }

    @Data
    public static class TenantConfig {
        @Min(7) @Max(730)
        private Integer retentionDays = 90;
        
        @Min(100) @Max(100000)
        private Integer maxEventsPerSecond = 1000;
        
        private Boolean enableAI = true;
        
        @Min(12) @Max(128)
        private Integer kafkaPartitions = 64;
        
        private Map<String, String> customProperties;
    }
}
