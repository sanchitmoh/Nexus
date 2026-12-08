package com.nexus.alert.domain;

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
