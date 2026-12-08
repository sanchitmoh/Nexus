package com.nexusobserver.tools.provisioner;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.service.ProvisioningOrchestrator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for tenant provisioning.
 */
@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
class TenantProvisionerIT {

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.2"))
            .withReuse(true);

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("nexus")
            .withUsername("nexus")
            .withPassword("nexus_dev")
            .withReuse(true);

    @Autowired
    private ProvisioningOrchestrator orchestrator;

    @Test
    void shouldProvisionTenant() {
        // Given
        var request = new TenantProvisionRequest();
        request.setTenantId("test-tenant");
        request.setName("Test Tenant");
        request.setPlan(TenantProvisionRequest.Plan.PRO);

        var config = new TenantProvisionRequest.TenantConfig();
        config.setRetentionDays(90);
        config.setMaxEventsPerSecond(1000);
        config.setEnableAI(true);
        config.setKafkaPartitions(64);
        request.setConfig(config);

        // When
        var response = orchestrator.provisionTenant(request);

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getTenantId()).isEqualTo("test-tenant");
        assertThat(response.getStatus()).isIn(
                TenantProvisionRequest.ProvisioningStatus.PROVISIONED,
                TenantProvisionRequest.ProvisioningStatus.PROVISIONING
        );
        assertThat(response.getResources()).isNotEmpty();
        assertThat(response.getDurationMs()).isGreaterThan(0);
    }

    @Test
    void shouldValidateTenant() {
        // Given
        var tenantId = "test-tenant-validate";
        var request = new TenantProvisionRequest();
        request.setTenantId(tenantId);
        request.setName("Test Tenant Validate");
        request.setPlan(TenantProvisionRequest.Plan.FREE);

        orchestrator.provisionTenant(request);

        // When
        var validation = orchestrator.validateTenant(tenantId);

        // Then
        assertThat(validation).isNotNull();
        assertThat(validation).containsKeys("kafka", "postgres");
    }

    @Test
    void shouldDeprovisionTenant() {
        // Given
        var tenantId = "test-tenant-deprovision";
        var request = new TenantProvisionRequest();
        request.setTenantId(tenantId);
        request.setName("Test Tenant Deprovision");
        request.setPlan(TenantProvisionRequest.Plan.FREE);

        orchestrator.provisionTenant(request);

        // When
        var response = orchestrator.deprovisionTenant(tenantId);

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getTenantId()).isEqualTo(tenantId);
        assertThat(response.getResources()).isNotEmpty();
    }
}
