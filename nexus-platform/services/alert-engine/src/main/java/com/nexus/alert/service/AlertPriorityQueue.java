package com.nexus.alert.service;

import com.nexus.alert.domain.AlertState;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import org.springframework.stereotype.Component;

@Component
public class AlertPriorityQueue {

    private final PriorityQueue<AlertState> queue = new PriorityQueue<>(
            Comparator.comparingDouble((AlertState alert) -> AlertPriorityScorer.score(alert, Instant.now())).reversed()
    );

    public synchronized void offer(AlertState alert) {
        queue.removeIf(existing -> existing.alertId().equals(alert.alertId()));
        if (alert.open()) {
            queue.offer(alert);
        }
    }

    public synchronized List<AlertState> top(String tenantId, int limit) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        return queue.stream()
                .filter(alert -> tenantId.equals(alert.tenantId()))
                .sorted(Comparator.comparingDouble((AlertState alert) -> AlertPriorityScorer.score(alert, Instant.now())).reversed())
                .limit(limit)
                .toList();
    }
}
