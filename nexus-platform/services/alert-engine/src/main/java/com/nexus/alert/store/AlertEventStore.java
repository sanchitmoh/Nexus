package com.nexus.alert.store;

import com.nexus.alert.domain.AlertDomainEvent;
import java.util.List;

/**
 * Append-only event store for the alert aggregate. The seam that lets the alert
 * lifecycle be event-sourced against either an in-memory map (tests) or Postgres
 * (prod) without the command/query services knowing which.
 */
public interface AlertEventStore {

    /** Events for one alert stream, in append order. Empty list if unknown. */
    List<AlertDomainEvent> load(String alertId);

    /** Every alert stream. Used by the query side to fold open alerts. */
    List<List<AlertDomainEvent>> loadAll();

    /** Append events to a stream. No-op on empty input. */
    void append(String alertId, List<AlertDomainEvent> events);
}
