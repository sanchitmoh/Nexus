package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ExecutionException;

/**
 * Provisions Kafka topics for a tenant.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaProvisioner {

    private final KafkaAdmin kafkaAdmin;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) throws ExecutionException, InterruptedException {
        var tenantId = request.getTenantId();
        var config = request.getConfig();
        var partitions = config != null && config.getKafkaPartitions() != null 
            ? config.getKafkaPartitions() : 64;
        var retentionMs = config != null && config.getRetentionDays() != null
            ? String.valueOf(config.getRetentionDays() * 24L * 60 * 60 * 1000) 
            : String.valueOf(90L * 24 * 60 * 60 * 1000);

        log.info("Provisioning Kafka topics for tenant_id={}, partitions={}", tenantId, partitions);

        try (var adminClient = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            var topics = List.of(
                String.format("%s.events.raw", tenantId),
                String.format("%s.events.processed", tenantId),
                String.format("%s.alerts", tenantId),
                String.format("%s.topology.changes", tenantId),
                String.format("%s.metrics.aggregated", tenantId)
            );

            var newTopics = new ArrayList<NewTopic>();
            for (String topic : topics) {
                var topicConfig = Map.of(
                    TopicConfig.RETENTION_MS_CONFIG, retentionMs,
                    TopicConfig.COMPRESSION_TYPE_CONFIG, "lz4",
                    TopicConfig.CLEANUP_POLICY_CONFIG, "delete"
                );

                newTopics.add(new NewTopic(topic, partitions, (short) 3)
                    .configs(topicConfig));
            }

            // Create topics
            var result = adminClient.createTopics(newTopics);
            result.all().get(); // Wait for completion

            log.info("Created {} Kafka topics for tenant_id={}", topics.size(), tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("kafka_topics")
                    .resourceId(String.join(", ", topics))
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail(String.format("%d topics with %d partitions", topics.size(), partitions))
                    .build();

        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().contains("already exists")) {
                log.warn("Kafka topics already exist for tenant_id={}", tenantId);
                return TenantProvisionResponse.SystemResource.builder()
                        .resourceType("kafka_topics")
                        .status(TenantProvisionResponse.ResourceStatus.ALREADY_EXISTS)
                        .detail("Topics already exist")
                        .build();
            }
            throw e;
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) throws ExecutionException, InterruptedException {
        log.info("Deprovisioning Kafka topics for tenant_id={}", tenantId);

        try (var adminClient = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            var topics = List.of(
                String.format("%s.events.raw", tenantId),
                String.format("%s.events.processed", tenantId),
                String.format("%s.alerts", tenantId),
                String.format("%s.topology.changes", tenantId),
                String.format("%s.metrics.aggregated", tenantId)
            );

            var result = adminClient.deleteTopics(topics);
            result.all().get(); // Wait for completion

            log.info("Deleted {} Kafka topics for tenant_id={}", topics.size(), tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("kafka_topics")
                    .resourceId(String.join(", ", topics))
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail(String.format("Deleted %d topics", topics.size()))
                    .build();
        }
    }

    public boolean validate(String tenantId) {
        try (var adminClient = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            var topics = Set.of(
                String.format("%s.events.raw", tenantId),
                String.format("%s.events.processed", tenantId),
                String.format("%s.alerts", tenantId)
            );

            var result = adminClient.listTopics();
            var existingTopics = result.names().get();

            return existingTopics.containsAll(topics);
        } catch (Exception e) {
            log.error("Kafka validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
