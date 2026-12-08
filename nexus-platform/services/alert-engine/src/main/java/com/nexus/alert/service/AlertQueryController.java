package com.nexus.alert.service;

import com.nexus.alert.correlation.IncidentEvent;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.store.IncidentStore;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AlertQueryController {

    private final AlertQueryService alertQueryService;
    private final IncidentStore incidentStore;

    public AlertQueryController(AlertQueryService alertQueryService, IncidentStore incidentStore) {
        this.alertQueryService = alertQueryService;
        this.incidentStore = incidentStore;
    }

    @GetMapping({"/v1/alerts/open", "/api/v1/alerts/open"})
    public List<AlertState> openAlerts(@RequestHeader("X-Tenant-Id") String tenantId) {
        return alertQueryService.openAlerts(tenantId);
    }

    @GetMapping({"/v1/alerts/priority", "/api/v1/alerts/priority"})
    public List<AlertState> priorityAlerts(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(defaultValue = "25") int limit) {
        return alertQueryService.priorityQueue(tenantId, limit);
    }

    @GetMapping({"/v1/incidents", "/api/v1/incidents"})
    public List<IncidentEvent> incidents(@RequestHeader("X-Tenant-Id") String tenantId) {
        return incidentStore.findByTenant(tenantId);
    }
}
