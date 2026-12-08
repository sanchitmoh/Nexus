package com.nexusobserver.tools.provisioner.service;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import com.nexusobserver.tools.provisioner.service.provisioners.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates tenant provisioning across multiple systems.
 * Handles rollback on failure to maintain consistency.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProvisioningOrchestrator {

    private final KafkaProvisioner kafkaProvisioner;
    private final ClickHouseProvisioner clickHouseProvisioner;
    private final PostgresProvisioner postgresProvisioner;
    private final MilvusProvisioner milvusProvisioner;
    private final Neo4jProvisioner neo4jProvisioner;
    private final RedisProvisioner redisProvisioner;
    private final FlagsmithProvisioner flagsmithProvisioner;
    private final KongProvisioner kongProvisioner;

    /**
     * Provisions a new tenant across all systems.
     * Executes in order and performs rollback on failure.
     */
    public TenantProvisionResponse provisionTenant(TenantProvisionRequest request) {
        var startTime = Instant.now();
        var resources = new ConcurrentHashMap<String, TenantProvisionResponse.SystemResource>();
        var rollbackNeeded = false;

        log.info("Starting tenant provisioning for tenant_id={}", request.getTenantId());

        try {
            // Step 1: Kafka Topics
            resources.put("kafka", kafkaProvisioner.provision(request));

            // Step 2: ClickHouse Tables
            resources.put("clickhouse", clickHouseProvisioner.provision(request));

            // Step 3: PostgreSQL Schema & User
            resources.put("postgres", postgresProvisioner.provision(request));

            // Step 4: Milvus Collection
            resources.put("milvus", milvusProvisioner.provision(request));

            // Step 5: Neo4j Graph Namespace
            resources.put("neo4j", neo4jProvisioner.provision(request));

            // Step 6: Redis Keyspaces
            resources.put("redis", redisProvisioner.provision(request));

            // Step 7: Flagsmith Environment
            resources.put("flagsmith", flagsmithProvisioner.provision(request));

            // Step 8: Kong Consumer & Credentials
            resources.put("kong", kongProvisioner.provision(request));

            log.info("Tenant provisioning completed successfully for tenant_id={}", request.getTenantId());

            return TenantProvisionResponse.builder()
                    .tenantId(request.getTenantId())
                    .status(TenantProvisionResponse.ProvisioningStatus.PROVISIONED)
                    .resources(resources)
                    .provisionedAt(Instant.now())
                    .durationMs(java.time.Duration.between(startTime, Instant.now()).toMillis())
                    .build();

        } catch (Exception e) {
            log.error("Tenant provisioning failed for tenant_id={}, initiating rollback", request.getTenantId(), e);
            rollbackNeeded = true;

            // Perform rollback in reverse order
            performRollback(request, resources);

            return TenantProvisionResponse.builder()
                    .tenantId(request.getTenantId())
                    .status(TenantProvisionResponse.ProvisioningStatus.ROLLED_BACK)
                    .resources(resources)
                    .errorMessage(e.getMessage())
                    .durationMs(java.time.Duration.between(startTime, Instant.now()).toMillis())
                    .build();
        }
    }

    /**
     * Deprovis ions tenant resources across all systems.
     */
    public TenantProvisionResponse deprovisionTenant(String tenantId) {
        var startTime = Instant.now();
        var resources = new ConcurrentHashMap<String, TenantProvisionResponse.SystemResource>();

        log.info("Starting tenant deprovisioning for tenant_id={}", tenantId);

        try {
            // Deprovision in reverse order
            resources.put("kong", kongProvisioner.deprovision(tenantId));
            resources.put("flagsmith", flagsmithProvisioner.deprovision(tenantId));
            resources.put("redis", redisProvisioner.deprovision(tenantId));
            resources.put("neo4j", neo4jProvisioner.deprovision(tenantId));
            resources.put("milvus", milvusProvisioner.deprovision(tenantId));
            resources.put("postgres", postgresProvisioner.deprovision(tenantId));
            resources.put("clickhouse", clickHouseProvisioner.deprovision(tenantId));
            resources.put("kafka", kafkaProvisioner.deprovision(tenantId));

            log.info("Tenant deprovisioning completed for tenant_id={}", tenantId);

            return TenantProvisionResponse.builder()
                    .tenantId(tenantId)
                    .status(TenantProvisionResponse.ProvisioningStatus.PROVISIONED)
                    .resources(resources)
                    .durationMs(java.time.Duration.between(startTime, Instant.now()).toMillis())
                    .build();

        } catch (Exception e) {
            log.error("Tenant deprovisioning encountered errors for tenant_id={}", tenantId, e);

            return TenantProvisionResponse.builder()
                    .tenantId(tenantId)
                    .status(TenantProvisionResponse.ProvisioningStatus.FAILED)
                    .resources(resources)
                    .errorMessage(e.getMessage())
                    .durationMs(java.time.Duration.between(startTime, Instant.now()).toMillis())
                    .build();
        }
    }

    /**
     * Validates tenant resources across all systems.
     */
    public Map<String, Boolean> validateTenant(String tenantId) {
        var validation = new HashMap<String, Boolean>();

        try {
            validation.put("kafka", kafkaProvisioner.validate(tenantId));
            validation.put("clickhouse", clickHouseProvisioner.validate(tenantId));
            validation.put("postgres", postgresProvisioner.validate(tenantId));
            validation.put("milvus", milvusProvisioner.validate(tenantId));
            validation.put("neo4j", neo4jProvisioner.validate(tenantId));
            validation.put("redis", redisProvisioner.validate(tenantId));
            validation.put("flagsmith", flagsmithProvisioner.validate(tenantId));
            validation.put("kong", kongProvisioner.validate(tenantId));
        } catch (Exception e) {
            log.error("Validation failed for tenant_id={}", tenantId, e);
        }

        return validation;
    }

    private void performRollback(TenantProvisionRequest request, Map<String, TenantProvisionResponse.SystemResource> resources) {
        log.info("Performing rollback for tenant_id={}", request.getTenantId());

        // Rollback in reverse order - best effort
        var rollbackOrder = List.of("kong", "flagsmith", "redis", "neo4j", "milvus", "postgres", "clickhouse", "kafka");

        for (String system : rollbackOrder) {
            if (resources.containsKey(system)) {
                try {
                    log.info("Rolling back {} for tenant_id={}", system, request.getTenantId());
                    
                    switch (system) {
                        case "kafka" -> kafkaProvisioner.deprovision(request.getTenantId());
                        case "clickhouse" -> clickHouseProvisioner.deprovision(request.getTenantId());
                        case "postgres" -> postgresProvisioner.deprovision(request.getTenantId());
                        case "milvus" -> milvusProvisioner.deprovision(request.getTenantId());
                        case "neo4j" -> neo4jProvisioner.deprovision(request.getTenantId());
                        case "redis" -> redisProvisioner.deprovision(request.getTenantId());
                        case "flagsmith" -> flagsmithProvisioner.deprovision(request.getTenantId());
                        case "kong" -> kongProvisioner.deprovision(request.getTenantId());
                    }

                    resources.get(system).setStatus(TenantProvisionResponse.ResourceStatus.ROLLED_BACK);
                } catch (Exception e) {
                    log.error("Rollback failed for {} and tenant_id={}", system, request.getTenantId(), e);
                    resources.get(system).setStatus(TenantProvisionResponse.ResourceStatus.FAILED);
                    resources.get(system).setErrorMessage("Rollback failed: " + e.getMessage());
                }
            }
        }
    }
}
