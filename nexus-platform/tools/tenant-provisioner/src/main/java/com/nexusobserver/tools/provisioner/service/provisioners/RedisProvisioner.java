package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Provisions Redis keyspace for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisProvisioner {

    private final StringRedisTemplate redisTemplate;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();

        log.info("Provisioning Redis keyspace for tenant_id={}", tenantId);

        try {
            // Create tenant metadata key
            var metadataKey = String.format("tenant:%s:metadata", tenantId);
            redisTemplate.opsForHash().put(metadataKey, "name", request.getName());
            redisTemplate.opsForHash().put(metadataKey, "plan", request.getPlan().name());
            redisTemplate.opsForHash().put(metadataKey, "provisioned_at", String.valueOf(System.currentTimeMillis()));

            // Initialize rate limit counters
            var rateLimitKey = String.format("ratelimit:%s", tenantId);
            redisTemplate.opsForValue().set(rateLimitKey, "0");

            log.info("Created Redis keyspace for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("redis_keyspace")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail("Metadata and rate limit keys created")
                    .build();

        } catch (Exception e) {
            log.error("Redis provisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to provision Redis keyspace", e);
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        log.info("Deprovisioning Redis keyspace for tenant_id={}", tenantId);

        try {
            // Delete all tenant keys
            var keys = redisTemplate.keys(String.format("*%s*", tenantId));
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }

            log.info("Deleted Redis keyspace for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("redis_keyspace")
                    .resourceId(tenantId)
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail(String.format("Deleted %d keys", keys != null ? keys.size() : 0))
                    .build();

        } catch (Exception e) {
            log.error("Redis deprovisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to deprovision Redis keyspace", e);
        }
    }

    public boolean validate(String tenantId) {
        try {
            var metadataKey = String.format("tenant:%s:metadata", tenantId);
            return Boolean.TRUE.equals(redisTemplate.hasKey(metadataKey));

        } catch (Exception e) {
            log.error("Redis validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
