package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.springframework.stereotype.Service;

/**
 * Provisions Neo4j graph namespace for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Neo4jProvisioner {

    private final Driver neo4jDriver;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();

        log.info("Provisioning Neo4j namespace for tenant_id={}", tenantId);

        try (var session = neo4jDriver.session()) {
            // Create tenant node
            session.run("""
                CREATE (t:Tenant {
                    tenantId: $tenantId,
                    name: $name,
                    plan: $plan,
                    provisionedAt: datetime()
                })
                """, 
                java.util.Map.of(
                    "tenantId", tenantId,
                    "name", request.getName(),
                    "plan", request.getPlan().name()
                ));

            // Create index for faster tenant queries
            try {
                session.run("CREATE INDEX tenant_id_index IF NOT EXISTS FOR (t:Tenant) ON (t.tenantId)");
            } catch (Exception e) {
                log.warn("Index already exists or failed to create: {}", e.getMessage());
            }

            log.info("Created Neo4j namespace for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("neo4j_namespace")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail("Tenant node and index created")
                    .build();

        } catch (Exception e) {
            log.error("Neo4j provisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to provision Neo4j namespace", e);
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        log.info("Deprovisioning Neo4j namespace for tenant_id={}", tenantId);

        try (var session = neo4jDriver.session()) {
            // Delete all tenant nodes and relationships
            session.run("""
                MATCH (t:Tenant {tenantId: $tenantId})
                OPTIONAL MATCH (t)-[r]-()
                DELETE r, t
                """,
                java.util.Map.of("tenantId", tenantId));

            log.info("Deleted Neo4j namespace for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("neo4j_namespace")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail("Tenant node and relationships deleted")
                    .build();

        } catch (Exception e) {
            log.error("Neo4j deprovisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to deprovision Neo4j namespace", e);
        }
    }

    public boolean validate(String tenantId) {
        try (var session = neo4jDriver.session()) {
            var result = session.run("""
                MATCH (t:Tenant {tenantId: $tenantId})
                RETURN count(t) AS count
                """,
                java.util.Map.of("tenantId", tenantId));

            return result.single().get("count").asLong() > 0;

        } catch (Exception e) {
            log.error("Neo4j validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
