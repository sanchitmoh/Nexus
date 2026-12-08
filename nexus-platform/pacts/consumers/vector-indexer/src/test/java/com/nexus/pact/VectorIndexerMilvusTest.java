package com.nexus.pact;

import au.com.dius.pact.consumer.dsl.PactDslJsonArray;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pact consumer test for Vector Indexer -> Milvus contract.
 * 
 * This test defines the expected behavior of Milvus (provider) from the
 * perspective of the Vector Indexer (consumer).
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "milvus", port = "19530")
public class VectorIndexerMilvusTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Contract: Vector Indexer expects to insert embeddings into Milvus collection
     */
    @Pact(consumer = "vector-indexer")
    public RequestResponsePact insertEmbeddingContract(PactDslWithProvider builder) {
        // Create a sample embedding vector (1536 dimensions for OpenAI ada-002)
        PactDslJsonArray embeddingVector = new PactDslJsonArray();
        for (int i = 0; i < 10; i++) {  // Shortened for test
            embeddingVector.numberType(0.123 + (i * 0.001));
        }

        return builder
            .given("collection tenant_123_embeddings exists")
            .uponReceiving("insert embedding request")
            .path("/v2/vectordb/entities/insert")
            .method("POST")
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .stringValue("collectionName", "tenant_123_embeddings")
                .array("data")
                    .object()
                        .stringMatcher("id", "[a-f0-9-]{36}", "550e8400-e29b-41d4-a716-446655440000")
                        .array("vector", embeddingVector)
                        .object("metadata")
                            .uuid("event_id")
                            .stringType("event_type", "span.received")
                            .stringType("service_name", "api-gateway")
                            .datetime("timestamp", "yyyy-MM-dd'T'HH:mm:ss'Z'", "2026-07-21T10:30:00Z")
                        .closeObject()
                    .closeObject()
                .closeArray()
            )
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .numberValue("code", 0)
                .stringValue("message", "success")
                .object("data")
                    .array("insertIds")
                        .stringValue("550e8400-e29b-41d4-a716-446655440000")
                    .closeArray()
                    .numberValue("insertCount", 1)
                .closeObject()
            )
            .toPact();
    }

    /**
     * Contract: Vector Indexer expects to query similar vectors from Milvus
     */
    @Pact(consumer = "vector-indexer")
    public RequestResponsePact searchSimilarVectorsContract(PactDslWithProvider builder) {
        // Query vector
        PactDslJsonArray queryVector = new PactDslJsonArray();
        for (int i = 0; i < 10; i++) {
            queryVector.numberType(0.125 + (i * 0.001));
        }

        return builder
            .given("embeddings exist in collection")
            .uponReceiving("search for similar vectors")
            .path("/v2/vectordb/entities/search")
            .method("POST")
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .stringValue("collectionName", "tenant_123_embeddings")
                .array("data", queryVector)
                .numberValue("limit", 10)
                .stringValue("metricType", "COSINE")
                .array("outputFields")
                    .stringValue("id")
                    .stringValue("metadata")
                .closeArray()
            )
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .numberValue("code", 0)
                .array("data")
                    .object()
                        .stringType("id")
                        .numberType("distance", 0.95)
                        .object("metadata")
                            .stringType("event_type", "span.received")
                            .stringType("service_name", "api-gateway")
                        .closeObject()
                    .closeObject()
                .closeArray()
            )
            .toPact();
    }

    /**
     * Contract: Vector Indexer expects to create a collection in Milvus
     */
    @Pact(consumer = "vector-indexer")
    public RequestResponsePact createCollectionContract(PactDslWithProvider builder) {
        return builder
            .given("Milvus is ready")
            .uponReceiving("create collection request")
            .path("/v2/vectordb/collections/create")
            .method("POST")
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .stringValue("collectionName", "tenant_123_embeddings")
                .array("schema")
                    .object()
                        .stringValue("fieldName", "id")
                        .stringValue("dataType", "VarChar")
                        .booleanValue("isPrimary", true)
                        .numberValue("maxLength", 64)
                    .closeObject()
                    .object()
                        .stringValue("fieldName", "vector")
                        .stringValue("dataType", "FloatVector")
                        .numberValue("dimension", 1536)
                    .closeObject()
                    .object()
                        .stringValue("fieldName", "metadata")
                        .stringValue("dataType", "JSON")
                    .closeObject()
                .closeArray()
                .object("indexParams")
                    .stringValue("metricType", "COSINE")
                    .stringValue("indexType", "IVF_FLAT")
                    .object("params")
                        .numberValue("nlist", 1024)
                    .closeObject()
                .closeObject()
            )
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .numberValue("code", 0)
                .stringValue("message", "collection created successfully")
            )
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "insertEmbeddingContract")
    void testInsertEmbedding(au.com.dius.pact.consumer.MockServer mockServer) throws Exception {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/v2/vectordb/entities/insert";
        
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("collectionName", "tenant_123_embeddings");
        
        List<Double> vector = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            vector.add(0.123 + (i * 0.001));
        }
        
        Map<String, Object> embedding = new HashMap<>();
        embedding.put("id", "550e8400-e29b-41d4-a716-446655440000");
        embedding.put("vector", vector);
        embedding.put("metadata", Map.of(
            "event_id", UUID.randomUUID().toString(),
            "event_type", "span.received",
            "service_name", "api-gateway",
            "timestamp", "2026-07-21T10:30:00Z"
        ));
        
        requestBody.put("data", List.of(embedding));
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        
        // Act
        ResponseEntity<String> response = restTemplate.postForEntity(url, request, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        
        @SuppressWarnings("unchecked")
        Map<String, Object> responseBody = objectMapper.readValue(response.getBody(), Map.class);
        assertThat(responseBody.get("code")).isEqualTo(0);
        
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) responseBody.get("data");
        assertThat(data.get("insertCount")).isEqualTo(1);
    }

    @Test
    @PactTestFor(pactMethod = "searchSimilarVectorsContract")
    void testSearchSimilarVectors(au.com.dius.pact.consumer.MockServer mockServer) throws Exception {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/v2/vectordb/entities/search";
        
        List<Double> queryVector = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            queryVector.add(0.125 + (i * 0.001));
        }
        
        Map<String, Object> requestBody = Map.of(
            "collectionName", "tenant_123_embeddings",
            "data", queryVector,
            "limit", 10,
            "metricType", "COSINE",
            "outputFields", List.of("id", "metadata")
        );
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        
        // Act
        ResponseEntity<String> response = restTemplate.postForEntity(url, request, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        
        @SuppressWarnings("unchecked")
        Map<String, Object> responseBody = objectMapper.readValue(response.getBody(), Map.class);
        assertThat(responseBody.get("code")).isEqualTo(0);
        
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> results = (List<Map<String, Object>>) responseBody.get("data");
        assertThat(results).isNotEmpty();
        assertThat(results.get(0)).containsKeys("id", "distance", "metadata");
    }

    @Test
    @PactTestFor(pactMethod = "createCollectionContract")
    void testCreateCollection(au.com.dius.pact.consumer.MockServer mockServer) throws Exception {
        // Arrange
        RestTemplate restTemplate = new RestTemplate();
        String url = mockServer.getUrl() + "/v2/vectordb/collections/create";
        
        Map<String, Object> requestBody = Map.of(
            "collectionName", "tenant_123_embeddings",
            "schema", List.of(
                Map.of("fieldName", "id", "dataType", "VarChar", "isPrimary", true, "maxLength", 64),
                Map.of("fieldName", "vector", "dataType", "FloatVector", "dimension", 1536),
                Map.of("fieldName", "metadata", "dataType", "JSON")
            ),
            "indexParams", Map.of(
                "metricType", "COSINE",
                "indexType", "IVF_FLAT",
                "params", Map.of("nlist", 1024)
            )
        );
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(requestBody, headers);
        
        // Act
        ResponseEntity<String> response = restTemplate.postForEntity(url, request, String.class);
        
        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        
        @SuppressWarnings("unchecked")
        Map<String, Object> responseBody = objectMapper.readValue(response.getBody(), Map.class);
        assertThat(responseBody.get("code")).isEqualTo(0);
        assertThat(responseBody.get("message")).isEqualTo("collection created successfully");
    }
}
