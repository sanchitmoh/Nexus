package com.nexusobserver.tools.provisioner.service.provisioners;

import com.nexusobserver.tools.provisioner.model.TenantProvisionRequest;
import com.nexusobserver.tools.provisioner.model.TenantProvisionResponse;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.DataType;
import io.milvus.param.ConnectParam;
import io.milvus.param.IndexType;
import io.milvus.param.MetricType;
import io.milvus.param.collection.*;
import io.milvus.param.index.CreateIndexParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Provisions Milvus collections for tenant embeddings.
 */
@Slf4j
@Service
public class MilvusProvisioner {

    @Value("${milvus.uri:http://localhost:19530}")
    private String milvusUri;

    public TenantProvisionResponse.SystemResource provision(TenantProvisionRequest request) {
        var tenantId = request.getTenantId();
        var collectionName = String.format("%s_embeddings", tenantId.replace("-", "_"));

        log.info("Provisioning Milvus collection for tenant_id={}", tenantId);

        try (var client = new MilvusServiceClient(ConnectParam.newBuilder()
                .withUri(milvusUri)
                .build())) {

            // Define fields
            var fields = List.of(
                FieldType.newBuilder()
                    .withName("id")
                    .withDataType(DataType.VarChar)
                    .withMaxLength(128)
                    .withPrimaryKey(true)
                    .build(),
                FieldType.newBuilder()
                    .withName("tenant_id")
                    .withDataType(DataType.VarChar)
                    .withMaxLength(64)
                    .build(),
                FieldType.newBuilder()
                    .withName("event_id")
                    .withDataType(DataType.VarChar)
                    .withMaxLength(128)
                    .build(),
                FieldType.newBuilder()
                    .withName("embedding")
                    .withDataType(DataType.FloatVector)
                    .withDimension(1536) // OpenAI embedding dimension
                    .build(),
                FieldType.newBuilder()
                    .withName("event_type")
                    .withDataType(DataType.VarChar)
                    .withMaxLength(128)
                    .build(),
                FieldType.newBuilder()
                    .withName("timestamp")
                    .withDataType(DataType.Int64)
                    .build()
            );

            // Create collection
            var createResult = client.createCollection(CreateCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .withFieldTypes(fields)
                    .withDescription(String.format("Event embeddings for tenant %s", tenantId))
                    .build());

            if (createResult.getStatus() != 0) {
                throw new RuntimeException("Failed to create Milvus collection: " + createResult.getMessage());
            }

            // Create index on embedding field
            var indexResult = client.createIndex(CreateIndexParam.newBuilder()
                    .withCollectionName(collectionName)
                    .withFieldName("embedding")
                    .withIndexType(IndexType.IVF_FLAT)
                    .withMetricType(MetricType.COSINE)
                    .withExtraParam("{\"nlist\":1024}")
                    .build());

            if (indexResult.getStatus() != 0) {
                throw new RuntimeException("Failed to create index: " + indexResult.getMessage());
            }

            // Load collection
            client.loadCollection(LoadCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .build());

            log.info("Created Milvus collection for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("milvus_collection")
                    .resourceId(collectionName)
                    .status(TenantProvisionResponse.ResourceStatus.CREATED)
                    .detail("Collection with COSINE similarity index")
                    .build();

        } catch (Exception e) {
            log.error("Milvus provisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to provision Milvus collection", e);
        }
    }

    public TenantProvisionResponse.SystemResource deprovision(String tenantId) {
        var collectionName = String.format("%s_embeddings", tenantId.replace("-", "_"));

        log.info("Deprovisioning Milvus collection for tenant_id={}", tenantId);

        try (var client = new MilvusServiceClient(ConnectParam.newBuilder()
                .withUri(milvusUri)
                .build())) {

            client.dropCollection(DropCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .build());

            log.info("Dropped Milvus collection for tenant_id={}", tenantId);

            return TenantProvisionResponse.SystemResource.builder()
                    .resourceType("milvus_collection")
                    .resourceId(collectionName)
                    .status(TenantProvisionResponse.ResourceStatus.ROLLED_BACK)
                    .detail("Collection dropped")
                    .build();

        } catch (Exception e) {
            log.error("Milvus deprovisioning failed for tenant_id={}", tenantId, e);
            throw new RuntimeException("Failed to deprovision Milvus collection", e);
        }
    }

    public boolean validate(String tenantId) {
        var collectionName = String.format("%s_embeddings", tenantId.replace("-", "_"));

        try (var client = new MilvusServiceClient(ConnectParam.newBuilder()
                .withUri(milvusUri)
                .build())) {

            var result = client.hasCollection(HasCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .build());

            return result.getData() != null && result.getData();

        } catch (Exception e) {
            log.error("Milvus validation failed for tenant_id={}", tenantId, e);
            return false;
        }
    }
}
