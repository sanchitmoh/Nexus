package com.nexus.ingestion;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import net.jqwik.api.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

/**
 * Bug Condition Exploration Test for Protocol Mismatch
 * 
 * **Validates: Requirements 1.1, 1.2, 1.3 (Bug Condition - Protocol Mismatch)**
 * 
 * **CRITICAL: This test MUST FAIL on unfixed code - failure confirms the bug exists**
 * 
 * This property-based test verifies that REST endpoints for OTLP JSON ingestion return
 * HTTP 404 on the unfixed codebase. The test generates valid OTLP JSON payloads and
 * sends them to /v1/traces, /v1/metrics, and /v1/logs endpoints.
 * 
 * **Expected Behavior on UNFIXED Code:**
 * - POST /v1/traces with valid OTLP JSON → returns 404 Not Found
 * - POST /v1/metrics with valid OTLP JSON → returns 404 Not Found  
 * - POST /v1/logs with valid OTLP JSON → returns 404 Not Found
 * 
 * **Expected Behavior on FIXED Code:**
 * - POST /v1/traces with valid OTLP JSON → returns 202 Accepted
 * - POST /v1/metrics with valid OTLP JSON → returns 202 Accepted
 * - POST /v1/logs with valid OTLP JSON → returns 202 Accepted
 * 
 * This test encodes the EXPECTED behavior (202) so it will validate the fix when it passes.
 * When run on unfixed code, it will FAIL with 404 responses, confirming the bug exists.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
public class RestProtocolBugExplorationTest {

    @LocalServerPort
    private int port;

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("nexus")
            .withUsername("nexus")
            .withPassword("nexus_test");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"));

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("nexus.redis.host", redis::getHost);
        registry.add("nexus.redis.port", redis::getFirstMappedPort);
        registry.add("nexus.kafka.schema-registry-url", () -> "mock://test");
    }

    @BeforeAll
    static void setup() {
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    @BeforeEach
    void setPort() {
        RestAssured.port = port;
    }

    /**
     * Property 1: Bug Condition - REST Endpoints Return 404
     * 
     * For any valid OTLP trace JSON payload POSTed to /v1/traces,
     * the FIXED system SHALL return HTTP 202 Accepted.
     * 
     * On UNFIXED code, this test WILL FAIL with 404, confirming the bug.
     */
    @Property(tries = 50)
    @Label("Bug Condition: POST /v1/traces returns 404 on unfixed code (expects 202 on fixed)")
    void restTracesEndpointReturns404OnUnfixedCode(@ForAll("validOtlpTraceJson") String tracePayload) {
        given()
            .contentType(ContentType.JSON)
            .body(tracePayload)
        .when()
            .post("/v1/traces")
        .then()
            .statusCode(202) // Expected behavior on FIXED code
            .body(emptyOrNullString()); // 202 Accepted with empty body
        
        // On UNFIXED code: This assertion FAILS because the endpoint returns 404
        // This failure is EXPECTED and CORRECT - it proves the REST endpoints don't exist
    }

    /**
     * Property 2: Bug Condition - REST Metrics Endpoint Returns 404
     * 
     * For any valid OTLP metrics JSON payload POSTed to /v1/metrics,
     * the FIXED system SHALL return HTTP 202 Accepted.
     * 
     * On UNFIXED code, this test WILL FAIL with 404, confirming the bug.
     */
    @Property(tries = 50)
    @Label("Bug Condition: POST /v1/metrics returns 404 on unfixed code (expects 202 on fixed)")
    void restMetricsEndpointReturns404OnUnfixedCode(@ForAll("validOtlpMetricsJson") String metricsPayload) {
        given()
            .contentType(ContentType.JSON)
            .body(metricsPayload)
        .when()
            .post("/v1/metrics")
        .then()
            .statusCode(202) // Expected behavior on FIXED code
            .body(emptyOrNullString());
        
        // On UNFIXED code: This assertion FAILS because the endpoint returns 404
    }

    /**
     * Property 3: Bug Condition - REST Logs Endpoint Returns 404
     * 
     * For any valid OTLP logs JSON payload POSTed to /v1/logs,
     * the FIXED system SHALL return HTTP 202 Accepted.
     * 
     * On UNFIXED code, this test WILL FAIL with 404, confirming the bug.
     */
    @Property(tries = 50)
    @Label("Bug Condition: POST /v1/logs returns 404 on unfixed code (expects 202 on fixed)")
    void restLogsEndpointReturns404OnUnfixedCode(@ForAll("validOtlpLogsJson") String logsPayload) {
        given()
            .contentType(ContentType.JSON)
            .body(logsPayload)
        .when()
            .post("/v1/logs")
        .then()
            .statusCode(202) // Expected behavior on FIXED code
            .body(emptyOrNullString());
        
        // On UNFIXED code: This assertion FAILS because the endpoint returns 404
    }

    // ========== Arbitraries (Test Data Generators) ==========

    /**
     * Generates valid OTLP trace JSON payloads
     * Follows OpenTelemetry Protocol specification for traces
     */
    @Provide
    Arbitrary<String> validOtlpTraceJson() {
        return Arbitraries.strings()
                .alpha()
                .ofMinLength(8)
                .ofMaxLength(16)
                .map(spanId -> String.format("""
                    {
                      "resourceSpans": [{
                        "resource": {
                          "attributes": [{
                            "key": "service.name",
                            "value": {"stringValue": "test-service"}
                          }]
                        },
                        "scopeSpans": [{
                          "spans": [{
                            "traceId": "000000000000000000000000%s",
                            "spanId": "%s",
                            "name": "test-operation",
                            "kind": 1,
                            "startTimeUnixNano": "1700000000000000000",
                            "endTimeUnixNano": "1700000000100000000",
                            "attributes": [{
                              "key": "http.method",
                              "value": {"stringValue": "GET"}
                            }]
                          }]
                        }]
                      }]
                    }
                    """, spanId.substring(0, Math.min(spanId.length(), 12)), spanId));
    }

    /**
     * Generates valid OTLP metrics JSON payloads
     * Follows OpenTelemetry Protocol specification for metrics
     */
    @Provide
    Arbitrary<String> validOtlpMetricsJson() {
        return Arbitraries.integers()
                .between(1, 10000)
                .map(value -> String.format("""
                    {
                      "resourceMetrics": [{
                        "resource": {
                          "attributes": [{
                            "key": "service.name",
                            "value": {"stringValue": "test-service"}
                          }]
                        },
                        "scopeMetrics": [{
                          "metrics": [{
                            "name": "http.server.duration",
                            "unit": "ms",
                            "gauge": {
                              "dataPoints": [{
                                "timeUnixNano": "1700000000000000000",
                                "asDouble": %d.5,
                                "attributes": [{
                                  "key": "http.status_code",
                                  "value": {"intValue": "200"}
                                }]
                              }]
                            }
                          }]
                        }]
                      }]
                    }
                    """, value));
    }

    /**
     * Generates valid OTLP logs JSON payloads
     * Follows OpenTelemetry Protocol specification for logs
     */
    @Provide
    Arbitrary<String> validOtlpLogsJson() {
        return Arbitraries.strings()
                .alpha()
                .ofMinLength(10)
                .ofMaxLength(50)
                .map(logMessage -> String.format("""
                    {
                      "resourceLogs": [{
                        "resource": {
                          "attributes": [{
                            "key": "service.name",
                            "value": {"stringValue": "test-service"}
                          }]
                        },
                        "scopeLogs": [{
                          "logRecords": [{
                            "timeUnixNano": "1700000000000000000",
                            "severityNumber": 9,
                            "severityText": "INFO",
                            "body": {"stringValue": "%s"},
                            "attributes": [{
                              "key": "log.source",
                              "value": {"stringValue": "application"}
                            }]
                          }]
                        }]
                      }]
                    }
                    """, logMessage));
    }
}
