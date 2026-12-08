package com.nexus.graph;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.neo4j.driver.TransactionContext;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TopologyGraphTest {

    @Mock
    private Driver driver;

    @Mock
    private Session session;

    @Mock
    private TransactionContext tx;

    @Mock
    private Result result;

    private TopologyGraph topologyGraph;

    @BeforeEach
    void setUp() {
        topologyGraph = new TopologyGraph(driver, false);
    }

    @Test
    void upsertEdge_shouldMergeBothServicesAndRelationship() {
        when(driver.session()).thenReturn(session);
        when(session.executeWrite(any())).thenReturn(null);

        topologyGraph.upsertEdge("tenant1", "api-gateway", "user-service");

        verify(session).executeWrite(any());
    }

    @Test
    void blastRadiusCypher_shouldReturnDownstreamServices() {
        TopologyGraph graph = new TopologyGraph(driver, false); // Disable GDS

        when(driver.session()).thenReturn(session);
        when(session.executeRead(any())).thenAnswer(invocation -> {
            return List.of("user-service", "order-service", "db-service");
        });

        List<String> downstream = graph.blastRadius("tenant1", "api-gateway", 5);

        assertThat(downstream).containsExactly("user-service", "order-service", "db-service");
    }

    @Test
    void getTopology_shouldReturnServicesAndEdges() {
        when(driver.session()).thenReturn(session);
        when(session.executeRead(any())).thenAnswer(invocation -> {
            return Map.of(
                    "tenantId", "tenant1",
                    "services", List.of("api", "user", "db"),
                    "edges", List.of(
                            Map.of("source", "api", "target", "user", "weight", 100),
                            Map.of("source", "user", "target", "db", "weight", 50)
                    ),
                    "serviceCount", 3,
                    "edgeCount", 2
            );
        });

        Map<String, Object> topology = topologyGraph.getTopology("tenant1");

        assertThat(topology).containsKeys("tenantId", "services", "edges", "serviceCount", "edgeCount");
        assertThat(topology.get("serviceCount")).isEqualTo(3);
        assertThat(topology.get("edgeCount")).isEqualTo(2);
    }
}
