package com.nexus.graph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/**
 * Service topology as a graph: {@code (:Service)-[:CALLS]->(:Service)}. Upserts are idempotent
 * (MERGE), so replaying {@code topology.changes} converges rather than duplicating.
 * 
 * Uses Neo4j GDS (Graph Data Science) for efficient graph algorithms:
 * - BFS for blast radius calculation
 * - Dijkstra for critical path analysis
 * - In-memory projections for performance
 */
@Repository
public class TopologyGraph {

    private static final Logger log = LoggerFactory.getLogger(TopologyGraph.class);

    private final Driver driver;
    private final boolean enableGds;
    private final Map<String, Boolean> projectionCache = new HashMap<>();

    public TopologyGraph(Driver driver) {
        this(driver, true);
    }

    @Autowired
    public TopologyGraph(
            Driver driver,
            @Value("${nexus.graph.enable-gds-projections:true}") boolean enableGds
    ) {
        this.driver = driver;
        this.enableGds = enableGds;
    }

    /** MERGE both services (scoped by tenant) and the CALLS edge between them. */
    public void upsertEdge(String tenantId, String fromService, String toService) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> {
                tx.run("MERGE (a:Service {tenant: $tenant, name: $from}) "
                                + "MERGE (b:Service {tenant: $tenant, name: $to}) "
                                + "MERGE (a)-[r:CALLS]->(b) "
                                + "ON CREATE SET r.weight = 1, r.created_at = datetime() "
                                + "ON MATCH SET r.weight = r.weight + 1, r.last_seen = datetime()",
                        org.neo4j.driver.Values.parameters("tenant", tenantId, "from", fromService, "to", toService));
                return null;
            });
            
            // Invalidate projection cache for this tenant
            projectionCache.remove(graphName(tenantId));
        }
    }

    /** Services reachable downstream of the given one (its blast radius) within maxDepth hops. */
    public List<String> blastRadius(String tenantId, String service, int maxDepth) {
        if (enableGds) {
            return blastRadiusGds(tenantId, service, maxDepth);
        } else {
            return blastRadiusCypher(tenantId, service, maxDepth);
        }
    }

    /**
     * Calculate blast radius using Cypher path matching.
     * Slower but doesn't require GDS plugin.
     */
    private List<String> blastRadiusCypher(String tenantId, String service, int maxDepth) {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run(
                            "MATCH (s:Service {tenant: $tenant, name: $name})-[:CALLS*1.." + maxDepth + "]->(d:Service) "
                                    + "RETURN DISTINCT d.name AS name ORDER BY name",
                            org.neo4j.driver.Values.parameters("tenant", tenantId, "name", service))
                    .list(record -> record.get("name").asString()));
        }
    }

    /**
     * Calculate blast radius using Neo4j GDS BFS algorithm.
     * Much faster for large graphs (100x+) due to in-memory projection.
     */
    private List<String> blastRadiusGds(String tenantId, String service, int maxDepth) {
        try (Session session = driver.session()) {
            String graphName = graphName(tenantId);
            
            // Ensure in-memory projection exists
            if (!projectionCache.getOrDefault(graphName, false)) {
                ensureProjection(session, tenantId, graphName);
                projectionCache.put(graphName, true);
            }

            // Run BFS from source node
            String cypher = """
                MATCH (start:Service {tenant: $tenant, name: $service})
                WITH gds.graph.exists($graphName) AS exists, start
                WHERE exists
                CALL gds.bfs.stream($graphName, {
                    sourceNode: id(start),
                    maxDepth: $maxDepth
                })
                YIELD path
                WITH nodes(path) AS pathNodes
                UNWIND pathNodes AS node
                WITH node
                WHERE node.name <> $service
                RETURN DISTINCT node.name AS name
                ORDER BY name
                """;

            Result result = session.run(cypher, org.neo4j.driver.Values.parameters(
                    "tenant", tenantId,
                    "service", service,
                    "graphName", graphName,
                    "maxDepth", maxDepth
            ));

            return result.list(record -> record.get("name").asString());
        } catch (Exception e) {
            log.warn("GDS blast radius failed, falling back to Cypher: {}", e.getMessage());
            return blastRadiusCypher(tenantId, service, maxDepth);
        }
    }

    /**
     * Calculate critical path using Dijkstra's algorithm.
     * Returns the shortest weighted path from source to target.
     */
    public Map<String, Object> criticalPath(String tenantId, String fromService, String toService) {
        if (!enableGds) {
            return Map.of("error", "GDS not enabled");
        }

        try (Session session = driver.session()) {
            String graphName = graphName(tenantId);
            
            if (!projectionCache.getOrDefault(graphName, false)) {
                ensureProjection(session, tenantId, graphName);
                projectionCache.put(graphName, true);
            }

            String cypher = """
                MATCH (source:Service {tenant: $tenant, name: $fromService})
                MATCH (target:Service {tenant: $tenant, name: $toService})
                WITH gds.graph.exists($graphName) AS exists, source, target
                WHERE exists
                CALL gds.shortestPath.dijkstra.stream($graphName, {
                    sourceNode: id(source),
                    targetNode: id(target),
                    relationshipWeightProperty: 'weight'
                })
                YIELD index, sourceNode, targetNode, totalCost, nodeIds, costs, path
                RETURN
                    [node IN nodes(path) | node.name] AS services,
                    totalCost,
                    size(nodes(path)) AS hops
                """;

            Result result = session.run(cypher, org.neo4j.driver.Values.parameters(
                    "tenant", tenantId,
                    "fromService", fromService,
                    "toService", toService,
                    "graphName", graphName
            ));

            if (result.hasNext()) {
                var record = result.single();
                return Map.of(
                        "fromService", fromService,
                        "toService", toService,
                        "services", record.get("services").asList(org.neo4j.driver.Value::asString),
                        "totalCost", record.get("totalCost").asDouble(),
                        "hops", record.get("hops").asInt()
                );
            } else {
                return Map.of("error", "No path found");
            }
        } catch (Exception e) {
            log.error("Critical path calculation failed", e);
            return Map.of("error", e.getMessage());
        }
    }

    /**
     * Get all services and their relationships for a tenant.
     * Useful for visualization.
     */
    public Map<String, Object> getTopology(String tenantId) {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> {
                // Get all services
                var servicesResult = tx.run(
                        "MATCH (s:Service {tenant: $tenant}) RETURN s.name AS name ORDER BY name",
                        org.neo4j.driver.Values.parameters("tenant", tenantId)
                );
                List<String> services = servicesResult.list(r -> r.get("name").asString());

                // Get all relationships
                var edgesResult = tx.run(
                        "MATCH (a:Service {tenant: $tenant})-[r:CALLS]->(b:Service) "
                                + "RETURN a.name AS source, b.name AS target, r.weight AS weight "
                                + "ORDER BY source, target",
                        org.neo4j.driver.Values.parameters("tenant", tenantId)
                );
                List<Map<String, Object>> edges = edgesResult.list(r -> Map.of(
                        "source", r.get("source").asString(),
                        "target", r.get("target").asString(),
                        "weight", r.get("weight").asInt(1)
                ));

                return Map.of(
                        "tenantId", tenantId,
                        "services", services,
                        "edges", edges,
                        "serviceCount", services.size(),
                        "edgeCount", edges.size()
                );
            });
        }
    }

    /**
     * Create or update in-memory graph projection for GDS algorithms.
     * This loads the graph into native memory for much faster traversals.
     */
    private void ensureProjection(Session session, String tenantId, String graphName) {
        try {
            // Check if projection exists
            String checkCypher = "CALL gds.graph.exists($graphName) YIELD exists RETURN exists";
            Result checkResult = session.run(checkCypher,
                    org.neo4j.driver.Values.parameters("graphName", graphName));
            
            if (checkResult.single().get("exists").asBoolean()) {
                log.debug("GDS projection '{}' already exists", graphName);
                return;
            }

            // Create projection
            String projectCypher = """
                CALL gds.graph.project(
                    $graphName,
                    {
                        Service: {
                            label: 'Service',
                            properties: ['name']
                        }
                    },
                    {
                        CALLS: {
                            type: 'CALLS',
                            orientation: 'NATURAL',
                            properties: ['weight']
                        }
                    },
                    {
                        nodeProperties: ['name'],
                        relationshipProperties: ['weight'],
                        nodeFilter: 'n.tenant = "' + tenantId + '"'
                    }
                )
                YIELD graphName AS name, nodeCount, relationshipCount
                RETURN name, nodeCount, relationshipCount
                """;

            Result result = session.run(projectCypher,
                    org.neo4j.driver.Values.parameters("graphName", graphName));
            
            if (result.hasNext()) {
                var record = result.single();
                log.info("Created GDS projection '{}': {} nodes, {} relationships",
                        graphName,
                        record.get("nodeCount").asLong(),
                        record.get("relationshipCount").asLong());
            }
        } catch (Exception e) {
            log.warn("Failed to create GDS projection '{}': {}", graphName, e.getMessage());
        }
    }

    /**
     * Drop in-memory projection to free memory.
     * Should be called when tenant is deleted or graph is significantly changed.
     */
    public void dropProjection(String tenantId) {
        String graphName = graphName(tenantId);
        try (Session session = driver.session()) {
            session.run("CALL gds.graph.drop($graphName)",
                    org.neo4j.driver.Values.parameters("graphName", graphName));
            projectionCache.remove(graphName);
            log.info("Dropped GDS projection '{}'", graphName);
        } catch (Exception e) {
            log.debug("Failed to drop GDS projection '{}': {}", graphName, e.getMessage());
        }
    }

    private static String graphName(String tenantId) {
        return "topology_" + tenantId.replaceAll("[^a-zA-Z0-9_]", "_");
    }
}
