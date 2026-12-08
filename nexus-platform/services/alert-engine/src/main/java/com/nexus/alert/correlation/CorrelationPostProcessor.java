package com.nexus.alert.correlation;

import com.nexus.alert.domain.AlertCommand;
import com.nexus.alert.domain.AlertState;
import com.nexus.alert.kafka.IncidentEventPublisher;
import com.nexus.alert.service.AlertCommandService;
import com.nexus.alert.service.AlertQueryService;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CorrelationPostProcessor {

    private final AlertQueryService queryService;
    private final AlertCommandService commandService;
    private final IncidentEventPublisher incidentEventPublisher;
    private final CorrelationEngine correlationEngine = new CorrelationEngine();
    private final Set<String> emittedIncidentIds = new HashSet<>();

    public CorrelationPostProcessor(
            AlertQueryService queryService,
            AlertCommandService commandService,
            IncidentEventPublisher incidentEventPublisher
    ) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.incidentEventPublisher = incidentEventPublisher;
    }

    @Scheduled(fixedDelayString = "${nexus.correlation.interval-ms:30000}")
    public void processOpenAlerts() {
        List<AlertState> openAlerts = queryService.allOpenAlertsForCorrelation();
        List<IncidentEvent> incidents = correlationEngine.correlate(openAlerts, Instant.now());
        for (IncidentEvent incident : incidents) {
            if (!emittedIncidentIds.add(incident.incidentId())) {
                continue;
            }
            incident.alertIds().forEach(alertId -> commandService.handle(new AlertCommand.SuppressAlert(
                    alertId,
                    incident.incidentId(),
                    "suppressed by correlation engine",
                    Instant.now()
            )));
            incidentEventPublisher.publish(incident);
        }
    }
}
