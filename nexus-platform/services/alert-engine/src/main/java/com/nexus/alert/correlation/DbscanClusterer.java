package com.nexus.alert.correlation;

import com.nexus.alert.domain.AlertState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public final class DbscanClusterer {

    private final double cosineThreshold;
    private final int minPoints;

    public DbscanClusterer(double cosineThreshold, int minPoints) {
        this.cosineThreshold = cosineThreshold;
        this.minPoints = minPoints;
    }

    public List<List<AlertState>> cluster(List<AlertState> alerts) {
        List<List<AlertState>> clusters = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        Set<String> clustered = new HashSet<>();

        for (AlertState alert : alerts) {
            if (!visited.add(alert.alertId())) {
                continue;
            }
            List<AlertState> neighbors = neighbors(alert, alerts);
            if (neighbors.size() < minPoints) {
                continue;
            }

            List<AlertState> cluster = new ArrayList<>();
            expand(alert, neighbors, alerts, visited, clustered, cluster);
            clusters.add(cluster);
        }

        return clusters;
    }

    private void expand(
            AlertState seed,
            List<AlertState> seedNeighbors,
            List<AlertState> alerts,
            Set<String> visited,
            Set<String> clustered,
            List<AlertState> cluster
    ) {
        cluster.add(seed);
        clustered.add(seed.alertId());
        Queue<AlertState> queue = new ArrayDeque<>(seedNeighbors);

        while (!queue.isEmpty()) {
            AlertState candidate = queue.remove();
            if (visited.add(candidate.alertId())) {
                List<AlertState> candidateNeighbors = neighbors(candidate, alerts);
                if (candidateNeighbors.size() >= minPoints) {
                    queue.addAll(candidateNeighbors);
                }
            }
            if (clustered.add(candidate.alertId())) {
                cluster.add(candidate);
            }
        }
    }

    private List<AlertState> neighbors(AlertState alert, List<AlertState> alerts) {
        return alerts.stream()
                .filter(candidate -> !candidate.alertId().equals(alert.alertId()))
                .filter(candidate -> CosineSimilarity.calculate(alert.embedding(), candidate.embedding()) >= cosineThreshold)
                .toList();
    }
}
