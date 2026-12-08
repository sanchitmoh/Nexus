package com.nexus.alert.service;

import com.nexus.alert.domain.AlertState;
import java.time.Duration;
import java.time.Instant;

public final class AlertPriorityScorer {

    private AlertPriorityScorer() {
    }

    public static double score(AlertState alert, Instant now) {
        long ageSeconds = Math.max(0L, Duration.between(alert.openedAt(), now).toSeconds());
        double recency = 1_000.0d / (1.0d + ageSeconds);
        return alert.severity().weight() * 100.0d
                + alert.blastRadius() * 10.0d
                + alert.score() * 5.0d
                + recency;
    }
}
