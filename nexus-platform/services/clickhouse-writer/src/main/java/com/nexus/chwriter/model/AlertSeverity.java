package com.nexus.chwriter.model;

/**
 * Local copy of AlertSeverity for consuming from alert.events topic.
 * Mirrors com.nexus.alert.domain.AlertSeverity from alert-engine.
 */
public enum AlertSeverity {
    INFO(1),
    WARNING(2),
    ERROR(3),
    CRITICAL(4);

    private final int weight;

    AlertSeverity(int weight) {
        this.weight = weight;
    }

    public int weight() {
        return weight;
    }
}
