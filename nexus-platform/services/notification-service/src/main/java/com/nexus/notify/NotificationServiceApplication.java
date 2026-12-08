package com.nexus.notify;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

@SpringBootApplication
public class NotificationServiceApplication {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }

    @Bean
    ObjectMapper incidentMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /** The delivery sink. Posts to Slack if a webhook is set, otherwise logs. */
    // ponytail: one channel. Add email/PagerDuty as more Consumer beans + a fan-out when actually needed.
    @Bean
    Consumer<IncidentNotification> notificationSink(@Value("${nexus.notify.slack-webhook:}") String webhook) {
        if (webhook.isBlank()) {
            return incident -> log.info("[incident] {} ({}) score={} — {}",
                    incident.incidentId(), incident.primaryService(), incident.maxScore(), incident.reason());
        }
        RestClient client = RestClient.create();
        return incident -> client.post().uri(webhook)
                .body(java.util.Map.of("text", "Incident %s on %s (score %.2f): %s"
                        .formatted(incident.incidentId(), incident.primaryService(),
                                incident.maxScore(), incident.reason())))
                .retrieve().toBodilessEntity();
    }
}
