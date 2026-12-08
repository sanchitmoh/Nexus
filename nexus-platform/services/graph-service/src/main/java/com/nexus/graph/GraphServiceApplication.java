package com.nexus.graph;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.neo4j.Neo4jRepositoriesAutoConfiguration;

/**
 * Builds a service-dependency graph in Neo4j from {@code topology.changes} and answers
 * blast-radius queries. Uses the plain Neo4j driver (Boot-autoconfigured), not SDN repositories.
 */
@SpringBootApplication(exclude = Neo4jRepositoriesAutoConfiguration.class)
public class GraphServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GraphServiceApplication.class, args);
    }
}
