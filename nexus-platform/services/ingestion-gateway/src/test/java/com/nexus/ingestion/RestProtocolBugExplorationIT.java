package com.nexus.ingestion;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.emptyOrNullString;

import com.nexus.shared.testutils.NexusPlatformContainers;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Integration test verifying REST OTLP JSON ingestion endpoints (/v1/traces, /v1/metrics, /v1/logs).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class RestProtocolBugExplorationIT {

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        NexusPlatformContainers.registerProperties(registry);
        registry.add("nexus.grpc.enabled", () -> "false");
        registry.add("spring.flyway.enabled", () -> "true");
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

    @Test
    void restTracesEndpointAcceptsOtlpJson() {
        validOtlpTraceJson().sampleStream().limit(10).forEach(tracePayload ->
                given()
                    .contentType(ContentType.JSON)
                    .body(tracePayload)
                .when()
                    .post("/v1/traces")
                .then()
                    .statusCode(202)
                    .body(emptyOrNullString()));
    }

    @Test
    void restMetricsEndpointAcceptsOtlpJson() {
        validOtlpMetricsJson().sampleStream().limit(10).forEach(metricsPayload ->
                given()
                    .contentType(ContentType.JSON)
                    .body(metricsPayload)
                .when()
                    .post("/v1/metrics")
                .then()
                    .statusCode(202)
                    .body(emptyOrNullString()));
    }

    @Test
    void restLogsEndpointAcceptsOtlpJson() {
        validOtlpLogsJson().sampleStream().limit(10).forEach(logsPayload ->
                given()
                    .contentType(ContentType.JSON)
                    .body(logsPayload)
                .when()
                    .post("/v1/logs")
                .then()
                    .statusCode(202)
                    .body(emptyOrNullString()));
    }

    static Arbitrary<String> validOtlpTraceJson() {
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

    static Arbitrary<String> validOtlpMetricsJson() {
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

    static Arbitrary<String> validOtlpLogsJson() {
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
