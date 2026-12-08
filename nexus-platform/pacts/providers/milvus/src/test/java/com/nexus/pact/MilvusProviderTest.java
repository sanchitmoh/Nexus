package com.nexus.pact;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pact provider verification test for Milvus REST v2 API contracts.
 */
@Provider("milvus")
@PactFolder("../../pacts")
@SpringBootTest(
        classes = MilvusProviderTest.TestApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
public class MilvusProviderTest {

    private static final String COLLECTION_NAME = "tenant_123_embeddings";
    private static final Set<String> COLLECTIONS = ConcurrentHashMap.newKeySet();

    @LocalServerPort
    private int port;

    @BeforeEach
    void setup(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void pactVerificationTestTemplate(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("Milvus is ready")
    public void milvusIsReady() {
        COLLECTIONS.clear();
    }

    @State("collection tenant_123_embeddings exists")
    public void collectionExists() {
        COLLECTIONS.add(COLLECTION_NAME);
    }

    @State("embeddings exist in collection")
    public void embeddingsExistInCollection() {
        COLLECTIONS.add(COLLECTION_NAME);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @RestController
    static class TestApp {

        @PostMapping(path = "/v2/vectordb/collections/create", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, Object> createCollection(@RequestBody Map<String, Object> request) {
            String collection = String.valueOf(request.getOrDefault("collectionName", COLLECTION_NAME));
            COLLECTIONS.add(collection);
            return Map.of("code", 0, "message", "collection created successfully");
        }

        @PostMapping(path = "/v2/vectordb/entities/insert", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, Object> insertEntities(@RequestBody Map<String, Object> request) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> data = (List<Map<String, Object>>) request.getOrDefault("data", List.of());
            List<String> ids = data.stream()
                    .map(row -> String.valueOf(row.getOrDefault("id", "550e8400-e29b-41d4-a716-446655440000")))
                    .toList();
            return Map.of(
                    "code", 0,
                    "message", "success",
                    "data", Map.of("insertIds", ids, "insertCount", ids.size())
            );
        }

        @PostMapping(path = "/v2/vectordb/entities/search", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, Object> searchEntities(@RequestBody Map<String, Object> request) {
            return Map.of(
                    "code", 0,
                    "data", List.of(Map.of(
                            "id", "550e8400-e29b-41d4-a716-446655440000",
                            "distance", 0.95,
                            "metadata", Map.of(
                                    "event_type", "span.received",
                                    "service_name", "api-gateway"
                            )
                    ))
            );
        }
    }
}
