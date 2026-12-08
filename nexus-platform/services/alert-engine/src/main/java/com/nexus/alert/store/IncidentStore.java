package com.nexus.alert.store;

import com.nexus.alert.correlation.IncidentEvent;
import java.util.List;

/**
 * Persistence seam for correlated incidents. In-memory map (tests) or the shared
 * Postgres {@code incidents} table (prod).
 */
public interface IncidentStore {

    void save(IncidentEvent incident);

    List<IncidentEvent> findByTenant(String tenantId);
}
