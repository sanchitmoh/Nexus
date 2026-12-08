package com.nexus.alert.kafka;

import com.nexus.alert.service.AlertEvaluationService;
import com.nexus.shared.model.AnomalyScoredEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class AnomalyScoredConsumer {

    private final AlertEvaluationService evaluationService;

    public AnomalyScoredConsumer(AlertEvaluationService evaluationService) {
        this.evaluationService = evaluationService;
    }

    @KafkaListener(
            topics = "${nexus.kafka.topics.anomaly-scored:anomaly.scored}",
            groupId = "${nexus.kafka.consumer-group:alert-engine}"
    )
    public void consume(AnomalyScoredEvent event) {
        if (event != null) {
            evaluationService.evaluate(event);
        }
    }
}
