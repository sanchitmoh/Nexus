package com.nexus.graph;

import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TopologyController {

    private final TopologyGraph graph;

    public TopologyController(TopologyGraph graph) {
        this.graph = graph;
    }

    /**
     * Get blast radius: all services downstream of the given service.
     * Uses BFS traversal (GDS if enabled, Cypher otherwise).
     */
    @GetMapping("/api/v1/topology/blast-radius/{service}")
    public Map<String, Object> blastRadius(
            @PathVariable String service,
            @RequestParam String tenant,
            @RequestParam(defaultValue = "5") int depth) {
        List<String> downstream = graph.blastRadius(tenant, service, Math.max(1, Math.min(depth, 10)));
        return Map.of(
                "service", service,
                "tenant", tenant,
                "downstream", downstream,
                "blastRadius", downstream.size(),
                "maxDepth", Math.min(depth, 10)
        );
    }

    /**
     * Get critical path: shortest weighted path between two services.
     * Uses Dijkstra algorithm (requires GDS).
     */
    @GetMapping("/api/v1/topology/critical-path")
    public Map<String, Object> criticalPath(
            @RequestParam String tenant,
            @RequestParam String from,
            @RequestParam String to) {
        return graph.criticalPath(tenant, from, to);
    }

    /**
     * Get full topology for a tenant: all services and relationships.
     * Useful for visualization.
     */
    @GetMapping("/api/v1/topology")
    public Map<String, Object> getTopology(@RequestParam String tenant) {
        return graph.getTopology(tenant);
    }

    /**
     * Drop in-memory GDS projection to free memory.
     * Should be called when tenant is deleted or after major topology changes.
     */
    @DeleteMapping("/api/v1/topology/projection")
    public Map<String, Object> dropProjection(@RequestParam String tenant) {
        graph.dropProjection(tenant);
        return Map.of("status", "ok", "message", "GDS projection dropped for tenant: " + tenant);
    }
}
