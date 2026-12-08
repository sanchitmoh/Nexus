package com.nexus.chwriter.model;

/**
 * Local copy of AlertStatus for consuming from alert.events topic.
 * Mirrors com.nexus.alert.domain.AlertStatus from alert-engine.
 */
public enum AlertStatus {
    OPEN,
    ACKNOWLEDGED,
    SUPPRESSED,
    RESOLVED,
    CORRELATED
}
