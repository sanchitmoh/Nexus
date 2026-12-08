package com.nexus.pact;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.DataType;
import io.milvus.param.ConnectParam;
import io.milvus.param.IndexType;
import io.milvus.param.MetricType;
import io.milvus.param.R;
import io.milvus.param.collection.CreateCollectionParam;
import io.milvus.param.collection.DropCollectionParam;
import io.milvus.param.collection.FieldType;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.dml.InsertParam;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.*;

/**
 * Pact provider verification test for Milvus.
 * 
 * Verifies that Milvus satisfies the contracts defined by consumers
 * (Vector Indexer, etc.).
 */
@Provider("milvus")
@PactFolder("../../../pacts")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
public class MilvusProviderTest {

    private static final String COLLECTION_NAME = "tenant_123_embeddings";
    private static final int VECTOR_DIM = 10; // Shortened for test (actual: 1536)

    @Container
    static GenericContainer<?> milvusContainer = new GenericContainer<>(DockerImageName.parse("milvusdb/milvus:v2.5.0"))
            .withCommand("milvus", "run", "standalone")
            .withExposedPorts(19530, 9091)
            .withEnv("ETCD_USE_EMBED", "true")
            .withEnv("COMMON_STORAGETYPE", "local");

    @LocalServerPort
    private int port;

    private MilvusServiceClient milvusClient;

    @BeforeEach
    void setup(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
        
        // Connect to Milvus
        milvusClient = new MilvusServiceClient(
            ConnectParam.newBuilder()
                .withHost(milvusContainer.getHost())
                .withPort(milvusContainer.getMappedPort(19530))
                .build()
        );
    }

    @AfterEach
    void cleanup() {
        if (milvusClient != null) {
            try {
                milvusClient.dropCollection(
                    DropCollectionParam.newBuilder()
                        .withCollectionName(COLLECTION_NAME)
                        .build()
                );
            } catch (Exception e) {
                // Ignore cleanup errors
            }
            milvusClient.close();
        }
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }

    /**
     * State handler: Ensure Milvus is ready
     */
    @State("Milvus is ready")
    public void milvusIsReady() {
        // Verify connection
        R<Boolean> healthCheck = milvusClient.checkHealth();
        if (healthCheck.getStatus() != 0) {
            throw new RuntimeException("Milvus is not healthy: " + healthCheck.getMessage());
        }
    }

    /**
     * State handler: Create collection for tenant-123
     */
    @State("collection tenant_123_embeddings exists")
    public void collectionExists() {
        // Define schema
        FieldType idField = FieldType.newBuilder()
            .withName("id")
            .withDataType(DataType.VarChar)
            .withMaxLength(64)
            .withPrimaryKey(true)
            .build();

        FieldType vectorField = FieldType.newBuilder()
            .withName("vector")
            .withDataType(DataType.FloatVector)
            .withDimension(VECTOR_DIM)
            .build();

        FieldType metadataField = FieldType.newBuilder()
            .withName("metadata")
            .withDataType(DataType.JSON)
            .build();

        // Create collection
        CreateCollectionParam createParam = CreateCollectionParam.newBuilder()
            .withCollectionName(COLLECTION_NAME)
            .addFieldType(idField)
            .addFieldType(vectorField)
            .addFieldType(metadataField)
            .build();

        R<Void> createResult = milvusClient.createCollection(createParam);
        if (createResult.getStatus() != 0) {
            throw new RuntimeException("Failed to create collection: " + createResult.getMessage());
        }

        // Create index on vector field
        milvusClient.createIndex(
            io.milvus.param.index.CreateIndexParam.newBuilder()
                .withCollectionName(COLLECTION_NAME)
                .withFieldName("vector")
                .withIndexType(IndexType.IVF_FLAT)
                .withMetricType(MetricType.COSINE)
                .withExtraParam("{\"nlist\":1024}")
                .build()
        );

        // Load collection into memory
        milvusClient.loadCollection(
            LoadCollectionParam.newBuilder()
                .withCollectionName(COLLECTION_NAME)
                .build()
        );
    }

    /**
     * State handler: Insert sample embeddings into collection
     */
    @State("embeddings exist in collection")
    public void embeddingsExistInCollection() {
        // First ensure collection exists
        collectionExists();

        // Prepare sample embeddings
        List<String> ids = Arrays.asList(
            UUID.randomUUID().toString(),
            UUID.randomUUID().toString(),
            UUID.randomUUID().toString()
        );

        List<List<Float>> vectors = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            List<Float> vector = new ArrayList<>();
            for (int j = 0; j < VECTOR_DIM; j++) {
                vector.add(0.123f + (j * 0.001f) + (i * 0.01f));
            }
            vectors.add(vector);
        }

        List<Map<String, Object>> metadata = Arrays.asList(
            Map.of(
                "event_type", "span.received",
                "service_name", "api-gateway",
                "timestamp", "2026-07-21T10:30:00Z"
            ),
            Map.of(
                "event_type", "metric.received",
                "service_name", "order-service",
                "timestamp", "2026-07-21T10:31:00Z"
            ),
            Map.of(
                "event_type", "log.received",
                "service_name", "checkout-service",
                "timestamp", "2026-07-21T10:32:00Z"
            )
        );

        // Insert embeddings
        List<InsertParam.Field> fields = Arrays.asList(
            new InsertParam.Field("id", ids),
            new InsertParam.Field("vector", vectors),
            new InsertParam.Field("metadata", metadata)
        );

        InsertParam insertParam = InsertParam.newBuilder()
            .withCollectionName(COLLECTION_NAME)
            .withFields(fields)
            .build();

        R<io.milvus.grpc.MutationResult> insertResult = milvusClient.insert(insertParam);
        if (insertResult.getStatus() != 0) {
            throw new RuntimeException("Failed to insert embeddings: " + insertResult.getMessage());
        }

        // Flush to ensure data is persisted
        milvusClient.flush(
            io.milvus.param.dml.FlushParam.newBuilder()
                .withCollectionNames(Collections.singletonList(COLLECTION_NAME))
                .build()
        );
    }

    /**
     * Verification method: Validate that Milvus can accept insert requests
     */
    @State("verify insert capability")
    public void verifyInsertCapability() {
        collectionExists();
        
        // Attempt a test insert
        List<String> testIds = Collections.singletonList(UUID.randomUUID().toString());
        List<List<Float>> testVectors = new ArrayList<>();
        List<Float> testVector = new ArrayList<>();
        for (int i = 0; i < VECTOR_DIM; i++) {
            testVector.add(0.5f);
        }
        testVectors.add(testVector);
        List<Map<String, Object>> testMetadata = Collections.singletonList(
            Map.of("test", "data")
        );

        List<InsertParam.Field> fields = Arrays.asList(
            new InsertParam.Field("id", testIds),
            new InsertParam.Field("vector", testVectors),
            new InsertParam.Field("metadata", testMetadata)
        );

        InsertParam insertParam = InsertParam.newBuilder()
            .withCollectionName(COLLECTION_NAME)
            .withFields(fields)
            .build();

        R<io.milvus.grpc.MutationResult> result = milvusClient.insert(insertParam);
        if (result.getStatus() != 0) {
            throw new RuntimeException("Insert verification failed: " + result.getMessage());
        }
    }

    /**
     * Verification method: Validate that Milvus can handle search requests
     */
    @State("verify search capability")
    public void verifySearchCapability() {
        embeddingsExistInCollection();
        
        // Perform a test search
        List<Float> queryVector = new ArrayList<>();
        for (int i = 0; i < VECTOR_DIM; i++) {
            queryVector.add(0.125f + (i * 0.001f));
        }

        R<io.milvus.grpc.SearchResults> searchResult = milvusClient.search(
            io.milvus.param.dml.SearchParam.newBuilder()
                .withCollectionName(COLLECTION_NAME)
                .withMetricType(MetricType.COSINE)
                .withTopK(10)
                .withVectors(Collections.singletonList(queryVector))
                .withVectorFieldName("vector")
                .withOutFields(Arrays.asList("id", "metadata"))
                .build()
        );

        if (searchResult.getStatus() != 0) {
            throw new RuntimeException("Search verification failed: " + searchResult.getMessage());
        }
    }
}
