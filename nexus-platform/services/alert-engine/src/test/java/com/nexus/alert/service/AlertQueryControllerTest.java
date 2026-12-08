package com.nexus.alert.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexus.alert.correlation.IncidentEvent;
import com.nexus.alert.store.InMemoryAlertEventStore;
import com.nexus.alert.store.InMemoryAlertSnapshotStore;
import com.nexus.alert.store.InMemoryIncidentStore;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;

class AlertQueryControllerTest {

    private InMemoryIncidentStore incidentStore;
    private AlertQueryService alertQueryService;
    private AlertQueryController controller;

    @BeforeEach
    void setUp() {
        incidentStore = new InMemoryIncidentStore();
        alertQueryService = new AlertQueryService(
                new InMemoryAlertEventStore(),
                new InMemoryAlertSnapshotStore(),
                new AlertPriorityQueue()
        );
        controller = new AlertQueryController(alertQueryService, incidentStore);
    }

    @Test
    void incidentsReturnsOnlyRequestingTenantData() {
        IncidentEvent incidentA = new IncidentEvent(
                "inc-1", "tenant-a", "checkout",
                List.of("alert-1"), List.of("checkout"),
                0.95, Instant.parse("2026-07-05T12:00:00Z"), "Critical checkout failure"
        );
        IncidentEvent incidentB = new IncidentEvent(
                "inc-2", "tenant-b", "payments",
                List.of("alert-2"), List.of("payments"),
                0.85, Instant.parse("2026-07-05T12:05:00Z"), "Payment failure"
        );
        incidentStore.save(incidentA);
        incidentStore.save(incidentB);

        List<IncidentEvent> tenantAResult = controller.incidents("tenant-a");
        assertThat(tenantAResult).extracting(IncidentEvent::incidentId).containsExactly("inc-1");
        assertThat(tenantAResult).extracting(IncidentEvent::tenantId).containsExactly("tenant-a");

        List<IncidentEvent> tenantBResult = controller.incidents("tenant-b");
        assertThat(tenantBResult).extracting(IncidentEvent::incidentId).containsExactly("inc-2");
        assertThat(tenantBResult).extracting(IncidentEvent::tenantId).containsExactly("tenant-b");

        List<IncidentEvent> emptyResult = controller.incidents("tenant-unknown");
        assertThat(emptyResult).isEmpty();
    }

    @Test
    void incidentsEndpointEnforcesMandatoryTenantHeaderAnnotation() throws NoSuchMethodException {
        var method = AlertQueryController.class.getMethod("incidents", String.class);
        var annotations = method.getParameterAnnotations()[0];

        boolean hasRequestHeader = false;
        for (var annotation : annotations) {
            if (annotation instanceof RequestHeader rh) {
                hasRequestHeader = true;
                String headerName = rh.value().isEmpty() ? rh.name() : rh.value();
                assertThat(headerName).isEqualTo("X-Tenant-Id");
                assertThat(rh.required()).isTrue();
            }
        }
        assertThat(hasRequestHeader).isTrue();

        var getMapping = method.getAnnotation(GetMapping.class);
        assertThat(getMapping).isNotNull();
        assertThat(getMapping.value()).contains("/v1/incidents", "/api/v1/incidents");
    }

    @Test
    void incidentsWithNullOrBlankTenantReturnsEmpty() {
        IncidentEvent incidentA = new IncidentEvent(
                "inc-1", "tenant-a", "checkout",
                List.of("alert-1"), List.of("checkout"),
                0.95, Instant.now(), "Critical checkout failure"
        );
        incidentStore.save(incidentA);

        assertThat(controller.incidents(null)).isEmpty();
        assertThat(controller.incidents("   ")).isEmpty();
    }

    @Test
    void openAlertsEndpointEnforcesMandatoryTenantHeader() throws NoSuchMethodException {
        var method = AlertQueryController.class.getMethod("openAlerts", String.class);
        var annotations = method.getParameterAnnotations()[0];

        boolean hasRequestHeader = false;
        for (var annotation : annotations) {
            if (annotation instanceof RequestHeader rh) {
                hasRequestHeader = true;
                String headerName = rh.value().isEmpty() ? rh.name() : rh.value();
                assertThat(headerName).isEqualTo("X-Tenant-Id");
                assertThat(rh.required()).isTrue();
            }
        }
        assertThat(hasRequestHeader).isTrue();

        var getMapping = method.getAnnotation(GetMapping.class);
        assertThat(getMapping).isNotNull();
        assertThat(getMapping.value()).contains("/v1/alerts/open", "/api/v1/alerts/open");
    }

    @Test
    void priorityAlertsEndpointEnforcesMandatoryTenantHeader() throws NoSuchMethodException {
        var method = AlertQueryController.class.getMethod("priorityAlerts", String.class, int.class);
        var annotations = method.getParameterAnnotations()[0];

        boolean hasRequestHeader = false;
        for (var annotation : annotations) {
            if (annotation instanceof RequestHeader rh) {
                hasRequestHeader = true;
                String headerName = rh.value().isEmpty() ? rh.name() : rh.value();
                assertThat(headerName).isEqualTo("X-Tenant-Id");
                assertThat(rh.required()).isTrue();
            }
        }
        assertThat(hasRequestHeader).isTrue();

        var getMapping = method.getAnnotation(GetMapping.class);
        assertThat(getMapping).isNotNull();
        assertThat(getMapping.value()).contains("/v1/alerts/priority", "/api/v1/alerts/priority");
    }
}
