package com.nexus.graph;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Integration test for TopologyGraph using Testcontainers.
 * Skipped when SKIP_DOCKER_TESTS=true (use this on runners without Docker).
 */
@Testcontainers
@EnabledIfEnvironmentVariable(named = "SKIP_DOCKER_TESTS", matches = "^(?!true$).*", disabledReason = "Docker unavailable")
class TopologyGraphIT {

    @Container
    static final Neo4jContainer<?> NEO4J =
            new Neo4jContainer<>(DockerImageName.parse("neo4j:5-community")).withAdminPassword("nexus_dev");

    static Driver driver;
    static TopologyGraph graph;

    @BeforeAll
    static void setUp() {
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", "nexus_dev"));
        graph = new TopologyGraph(driver);
    }

    @AfterAll
    static void tearDown() {
        driver.close();
    }

    @Test
    void computesTransitiveBlastRadiusAndUpsertsIdempotently() {
        graph.upsertEdge("tenant-a", "checkout", "payments");
        graph.upsertEdge("tenant-a", "payments", "ledger");
        graph.upsertEdge("tenant-a", "checkout", "payments"); // duplicate — MERGE must not double the edge

        assertThat(graph.blastRadius("tenant-a", "checkout", 5))
                .containsExactly("ledger", "payments");
        assertThat(graph.blastRadius("tenant-a", "ledger", 5)).isEmpty();
    }

    @Test
    void tenantsAreIsolated() {
        graph.upsertEdge("tenant-b", "svc1", "svc2");

        assertThat(graph.blastRadius("tenant-a", "svc1", 5)).isEmpty();
        assertThat(graph.blastRadius("tenant-b", "svc1", 5)).containsExactly("svc2");
    }
}
