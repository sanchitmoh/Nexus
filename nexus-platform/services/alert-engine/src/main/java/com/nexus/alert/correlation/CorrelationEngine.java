package com.nexus.alert.correlation;

import com.nexus.alert.domain.AlertState;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class CorrelationEngine {

    private static final Duration WINDOW = Duration.ofMinutes(5);

    private final DbscanClusterer clusterer = new DbscanClusterer(0.85d, 1);

    public List<IncidentEvent> correlate(List<AlertState> alerts, Instant now) {
        Map<String, List<AlertState>> byTenant = alerts.stream()
                .filter(AlertState::open)
                .filter(alert -> !alert.openedAt().isBefore(now.minus(WINDOW)))
                .collect(Collectors.groupingBy(AlertState::tenantId, LinkedHashMap::new, Collectors.toList()));

        List<IncidentEvent> incidents = new ArrayList<>();
        for (Map.Entry<String, List<AlertState>> tenantGroup : byTenant.entrySet()) {
            List<List<AlertState>> blastRadiusGroups = groupByBlastRadiusOverlap(tenantGroup.getValue());
            for (List<AlertState> blastRadiusGroup : blastRadiusGroups) {
                List<List<AlertState>> dbscanClusters = clusterer.cluster(blastRadiusGroup);
                if (dbscanClusters.isEmpty() && blastRadiusGroup.size() > 1) {
                    dbscanClusters = List.of(blastRadiusGroup);
                }
                dbscanClusters.stream()
                        .filter(cluster -> cluster.size() > 1)
                        .map(cluster -> toIncident(tenantGroup.getKey(), cluster, now))
                        .forEach(incidents::add);
            }
        }
        return incidents;
    }

    private List<List<AlertState>> groupByBlastRadiusOverlap(List<AlertState> alerts) {
        List<List<AlertState>> groups = new ArrayList<>();
        Set<String> assigned = new HashSet<>();

        for (AlertState alert : alerts) {
            if (assigned.contains(alert.alertId())) {
                continue;
            }
            List<AlertState> group = new ArrayList<>();
            group.add(alert);
            assigned.add(alert.alertId());

            boolean expanded;
            do {
                expanded = false;
                Set<String> groupServices = group.stream()
                        .map(AlertState::affectedServices)
                        .flatMap(Collection::stream)
                        .collect(Collectors.toSet());
                for (AlertState candidate : alerts) {
                    if (assigned.contains(candidate.alertId())) {
                        continue;
                    }
                    if (overlaps(groupServices, candidate.affectedServices())) {
                        group.add(candidate);
                        assigned.add(candidate.alertId());
                        expanded = true;
                    }
                }
            } while (expanded);

            groups.add(group);
        }

        return groups;
    }

    private boolean overlaps(Set<String> leftServices, List<String> rightServices) {
        if (leftServices.isEmpty() || rightServices.isEmpty()) {
            return false;
        }
        for (String service : rightServices) {
            if (leftServices.contains(service)) {
                return true;
            }
        }
        return false;
    }

    private IncidentEvent toIncident(String tenantId, List<AlertState> cluster, Instant now) {
        List<AlertState> sortedAlerts = cluster.stream()
                .sorted(Comparator.comparing(AlertState::severity).reversed()
                        .thenComparing(AlertState::score, Comparator.reverseOrder()))
                .toList();
        AlertState primary = sortedAlerts.getFirst();
        List<String> affectedServices = cluster.stream()
                .map(AlertState::affectedServices)
                .flatMap(Collection::stream)
                .distinct()
                .toList();

        return new IncidentEvent(
                "incident-" + tenantId + "-" + Math.abs(sortedAlerts.stream()
                        .map(AlertState::alertId)
                        .sorted()
                        .collect(Collectors.joining("|"))
                        .hashCode()),
                tenantId,
                primary.serviceName(),
                sortedAlerts.stream().map(AlertState::alertId).toList(),
                affectedServices,
                sortedAlerts.stream().mapToDouble(AlertState::score).max().orElse(0.0d),
                now,
                "correlated " + sortedAlerts.size() + " alerts by blast-radius overlap and embedding similarity"
        );
    }
}
