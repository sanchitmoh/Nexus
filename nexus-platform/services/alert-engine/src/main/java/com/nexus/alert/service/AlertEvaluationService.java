package com.nexus.alert.service;

import com.nexus.alert.domain.AlertCommand;
import com.nexus.alert.domain.AlertSeverity;
import com.nexus.shared.model.AnomalyScoredEvent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class AlertEvaluationService {

    private final AlertCommandService commandService;

    public AlertEvaluationService(AlertCommandService commandService) {
        this.commandService = commandService;
    }

    public void evaluate(AnomalyScoredEvent anomaly) {
        commandService.handle(new AlertCommand.OpenAlert(
                "alert-" + anomaly.eventId(),
                anomaly.tenantId(),
                anomaly.serviceName(),
                anomaly.routeKey(),
                severity(anomaly.score()),
                anomaly.reason(),
                anomaly.score(),
                blastRadius(anomaly.dimensions()),
                anomaly.sourceEventId(),
                affectedServices(anomaly),
                embedding(anomaly.dimensions()),
                Instant.now()
        ));
    }

    private AlertSeverity severity(double score) {
        if (score >= 10.0d) {
            return AlertSeverity.CRITICAL;
        }
        if (score >= 5.0d) {
            return AlertSeverity.ERROR;
        }
        if (score >= 3.0d) {
            return AlertSeverity.WARNING;
        }
        return AlertSeverity.INFO;
    }

    private int blastRadius(Map<String, String> dimensions) {
        String value = dimensions.get("blast_radius");
        if (value == null || value.isBlank()) {
            return 1;
        }
        return Math.max(1, Integer.parseInt(value));
    }

    private List<String> affectedServices(AnomalyScoredEvent anomaly) {
        String services = anomaly.dimensions().get("affected_services");
        if (services == null || services.isBlank()) {
            return List.of(anomaly.serviceName());
        }
        return Arrays.stream(services.split(","))
                .map(String::trim)
                .filter(service -> !service.isBlank())
                .distinct()
                .toList();
    }

    private List<Double> embedding(Map<String, String> dimensions) {
        String value = dimensions.get("embedding");
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(component -> !component.isBlank())
                .map(Double::parseDouble)
                .toList();
    }
}
