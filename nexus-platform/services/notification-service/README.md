# Notification Service

## 📋 Overview

The **Notification Service** is responsible for delivering alert and incident notifications to various channels including WebSocket for real-time dashboard updates, PagerDuty for on-call escalation, Slack for team collaboration, and email for asynchronous notifications.

## 🎯 Responsibilities

- **Multi-Channel Delivery**: WebSocket, PagerDuty, Slack, Email, Webhook
- **Event Consumption**: Consume incident events from Kafka
- **Real-Time Push**: WebSocket connections for live dashboard updates
- **Delivery Tracking**: Track delivery status and retries
- **Template Rendering**: Format notifications with context-aware templates
- **Escalation Logic**: Automatic escalation on failed delivery
- **Rate Limiting**: Prevent notification storms

## 🏗️ Architecture

```
┌──────────────────────────────────────┐
│ Kafka Topics                         │
│ - incident.events                    │
│ - alert.events                       │
└──────────────┬───────────────────────┘
               │
               ↓
┌──────────────────────────────────────────────────────┐
│  Notification Service                                │
│  ┌────────────────────────────────────────────────┐  │
│  │ IncidentConsumer (@KafkaListener)              │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Notification Router                            │  │
│  │ - Parse incident event                         │  │
│  │ - Determine channels (user preferences)        │  │
│  │ - Route to appropriate sinks                   │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Channel Sinks                                  │  │
│  │ ┌────────────────────────────────────────────┐ │  │
│  │ │ WebSocket Sink                             │ │  │
│  │ │ - Broadcast to connected clients           │ │  │
│  │ └────────────────────────────────────────────┘ │  │
│  │ ┌────────────────────────────────────────────┐ │  │
│  │ │ PagerDuty Sink                             │ │  │
│  │ │ - Trigger incidents                        │ │  │
│  │ └────────────────────────────────────────────┘ │  │
│  │ ┌────────────────────────────────────────────┐ │  │
│  │ │ Slack Sink                                 │ │  │
│  │ │ - Post to channels                         │ │  │
│  │ └────────────────────────────────────────────┘ │  │
│  │ ┌────────────────────────────────────────────┐ │  │
│  │ │ Email Sink (planned)                       │ │  │
│  │ └────────────────────────────────────────────┘ │  │
│  └────────────────────────────────────────────────┘  │
│  ┌────────────────────────────────────────────────┐  │
│  │ Delivery Tracker                               │  │
│  │ - Log delivery attempts                        │  │
│  │ - Retry on failure                             │  │
│  └────────────────────────────────────────────────┘  │
└──────────────────────────────────────────────────────┘
```

## 🔧 Technology Stack

- **Java 21** with Virtual Threads
- **Spring Boot 3.4.6** with WebFlux
- **Spring WebSocket** for real-time push
- **Kafka 3.8** for event consumption
- **Jackson** for JSON parsing
- **HTTP Client** for PagerDuty/Slack/Webhook
- **Spring Mail** for email (planned)

## 📁 Project Structure

```
notification-service/
├── src/main/java/com/nexus/notify/
│   ├── NotificationServiceApplication.java   # Spring Boot entry point
│   ├── kafka/
│   │   └── IncidentConsumer.java             # Kafka incident consumer
│   ├── router/
│   │   └── NotificationRouter.java           # Channel routing logic
│   ├── sink/
│   │   ├── NotificationSink.java             # Sink interface
│   │   ├── WebSocketSink.java                # WebSocket broadcaster
│   │   ├── PagerDutySink.java                # PagerDuty integration
│   │   ├── SlackSink.java                    # Slack integration
│   │   └── EmailSink.java                    # Email sender (planned)
│   ├── model/
│   │   ├── IncidentNotification.java         # Notification model
│   │   ├── DeliveryResult.java               # Delivery status
│   │   └── NotificationChannel.java          # Enum: WEBSOCKET, PAGERDUTY, etc.
│   ├── template/
│   │   └── NotificationTemplateEngine.java   # Template rendering
│   └── tracker/
│       └── DeliveryTracker.java              # Track delivery attempts
├── src/main/resources/
│   ├── application.yml
│   └── templates/
│       ├── incident-created.txt              # Plain text template
│       └── incident-created.html             # HTML template
└── pom.xml
```

## ⚙️ Configuration

### application.yml

```yaml
spring:
  threads:
    virtual:
      enabled: true
  
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: notification-service
      auto-offset-reset: latest

nexus:
  notification:
    websocket:
      enabled: true
      path: /ws/notifications
    
    pagerduty:
      enabled: true
      api-key: ${PAGERDUTY_API_KEY:}
      api-url: https://api.pagerduty.com
      default-service-id: ${PAGERDUTY_SERVICE_ID:}
    
    slack:
      enabled: true
      webhook-url: ${SLACK_WEBHOOK_URL:}
      default-channel: "#alerts"
    
    email:
      enabled: false
      from: alerts@nexusobserver.io
      smtp-host: smtp.gmail.com
      smtp-port: 587
    
    retry:
      max-attempts: 3
      backoff-ms: 5000
    
    rate-limit:
      max-notifications-per-minute: 60
  
  kafka:
    topics:
      incident-events: incident.events
      alert-events: alert.events
```

## 🔑 Key Components

### 1. Incident Consumer

Kafka listener for incident events:

```java
@Service
@Slf4j
public class IncidentConsumer {
    
    private final ObjectMapper incidentMapper;
    private final Consumer<IncidentNotification> notificationSink;
    
    @KafkaListener(
        topics = "${nexus.kafka.topics.incident-events}",
        groupId = "notification-service"
    )
    public void consume(String payload) {
        boolean handled = handle(payload);
        
        if (!handled) {
            log.warn("Failed to handle incident event: {}", payload);
        }
    }
    
    boolean handle(String payload) {
        try {
            JsonNode root = incidentMapper.readTree(payload);
            
            String incidentId = root.path("incidentId").asText();
            String tenantId = root.path("tenantId").asText();
            String severity = root.path("severity").asText();
            String title = root.path("title").asText();
            int alertCount = root.path("alertCount").asInt();
            
            IncidentNotification notification = IncidentNotification.builder()
                .incidentId(incidentId)
                .tenantId(tenantId)
                .severity(severity)
                .title(title)
                .alertCount(alertCount)
                .timestamp(Instant.now())
                .build();
            
            notificationSink.accept(notification);
            return true;
            
        } catch (Exception e) {
            log.error("Error parsing incident event", e);
            return false;
        }
    }
}
```

### 2. Notification Router

Routes to appropriate channels based on preferences:

```java
@Service
public class NotificationRouter {
    
    private final Map<NotificationChannel, NotificationSink> sinks;
    private final DeliveryTracker tracker;
    
    public void route(IncidentNotification notification) {
        // Get user preferences for this tenant
        List<NotificationChannel> channels = 
            getUserPreferences(notification.tenantId());
        
        // Apply rate limiting
        if (!rateLimiter.tryAcquire(notification.tenantId())) {
            log.warn("Rate limit exceeded for tenant {}", notification.tenantId());
            return;
        }
        
        // Send to all configured channels
        for (NotificationChannel channel : channels) {
            NotificationSink sink = sinks.get(channel);
            if (sink != null && sink.isEnabled()) {
                CompletableFuture.runAsync(() -> {
                    try {
                        DeliveryResult result = sink.send(notification);
                        tracker.record(notification, channel, result);
                        
                        if (!result.success()) {
                            scheduleRetry(notification, channel);
                        }
                    } catch (Exception e) {
                        log.error("Failed to send notification via {}", channel, e);
                        tracker.recordFailure(notification, channel, e);
                    }
                });
            }
        }
    }
}
```

### 3. WebSocket Sink

Real-time push to connected clients:

```java
@Component
public class WebSocketSink implements NotificationSink {
    
    private final SimpMessagingTemplate messagingTemplate;
    
    @Override
    public DeliveryResult send(IncidentNotification notification) {
        try {
            // Broadcast to all subscribers for this tenant
            String destination = String.format(
                "/topic/incidents/%s",
                notification.tenantId()
            );
            
            messagingTemplate.convertAndSend(destination, notification);
            
            return DeliveryResult.success();
            
        } catch (Exception e) {
            return DeliveryResult.failure(e.getMessage());
        }
    }
    
    @Override
    public boolean isEnabled() {
        return notificationConfig.websocket().enabled();
    }
}

// WebSocket configuration
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    
    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        config.enableSimpleBroker("/topic");
        config.setApplicationDestinationPrefixes("/app");
    }
    
    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/notifications")
            .setAllowedOrigins("*")
            .withSockJS();
    }
}
```

### 4. PagerDuty Sink

Trigger PagerDuty incidents:

```java
@Component
public class PagerDutySink implements NotificationSink {
    
    private final HttpClient httpClient;
    private final PagerDutyConfig config;
    
    @Override
    public DeliveryResult send(IncidentNotification notification) {
        if (!config.enabled()) {
            return DeliveryResult.skipped("PagerDuty disabled");
        }
        
        try {
            Map<String, Object> event = Map.of(
                "routing_key", config.apiKey(),
                "event_action", "trigger",
                "payload", Map.of(
                    "summary", notification.title(),
                    "severity", mapSeverity(notification.severity()),
                    "source", "NexusObserver",
                    "custom_details", Map.of(
                        "incident_id", notification.incidentId(),
                        "tenant_id", notification.tenantId(),
                        "alert_count", notification.alertCount()
                    )
                )
            );
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.apiUrl() + "/v2/enqueue"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    new ObjectMapper().writeValueAsString(event)
                ))
                .build();
            
            HttpResponse<String> response = 
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            
            if (response.statusCode() == 202) {
                return DeliveryResult.success();
            } else {
                return DeliveryResult.failure(
                    "PagerDuty returned status " + response.statusCode()
                );
            }
            
        } catch (Exception e) {
            return DeliveryResult.failure(e.getMessage());
        }
    }
    
    private String mapSeverity(String severity) {
        return switch (severity) {
            case "CRITICAL" -> "critical";
            case "ERROR" -> "error";
            case "WARNING" -> "warning";
            default -> "info";
        };
    }
}
```

### 5. Slack Sink

Post to Slack channels:

```java
@Component
public class SlackSink implements NotificationSink {
    
    private final HttpClient httpClient;
    private final SlackConfig config;
    
    @Override
    public DeliveryResult send(IncidentNotification notification) {
        if (!config.enabled()) {
            return DeliveryResult.skipped("Slack disabled");
        }
        
        try {
            Map<String, Object> message = Map.of(
                "channel", config.defaultChannel(),
                "text", formatMessage(notification),
                "attachments", List.of(
                    Map.of(
                        "color", getSeverityColor(notification.severity()),
                        "fields", List.of(
                            Map.of("title", "Incident ID", "value", notification.incidentId(), "short", true),
                            Map.of("title", "Severity", "value", notification.severity(), "short", true),
                            Map.of("title", "Alerts", "value", notification.alertCount(), "short", true),
                            Map.of("title", "Tenant", "value", notification.tenantId(), "short", true)
                        )
                    )
                )
            );
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.webhookUrl()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    new ObjectMapper().writeValueAsString(message)
                ))
                .build();
            
            HttpResponse<String> response = 
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            
            if (response.statusCode() == 200) {
                return DeliveryResult.success();
            } else {
                return DeliveryResult.failure(
                    "Slack returned status " + response.statusCode()
                );
            }
            
        } catch (Exception e) {
            return DeliveryResult.failure(e.getMessage());
        }
    }
    
    private String formatMessage(IncidentNotification notification) {
        return String.format(
            "🚨 *%s Incident*: %s\n%d related alerts",
            notification.severity(),
            notification.title(),
            notification.alertCount()
        );
    }
    
    private String getSeverityColor(String severity) {
        return switch (severity) {
            case "CRITICAL" -> "#D32F2F";  // Red
            case "ERROR" -> "#F57C00";     // Orange
            case "WARNING" -> "#FBC02D";   // Yellow
            default -> "#1976D2";          // Blue
        };
    }
}
```

### 6. Delivery Tracker

Track delivery attempts and failures:

```java
@Component
public class DeliveryTracker {
    
    private final JdbcTemplate jdbc;
    
    public void record(IncidentNotification notification, 
                      NotificationChannel channel, 
                      DeliveryResult result) {
        String sql = """
            INSERT INTO notification_deliveries 
                (incident_id, tenant_id, channel, success, error_message, delivered_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
        
        jdbc.update(sql,
            notification.incidentId(),
            notification.tenantId(),
            channel.name(),
            result.success(),
            result.errorMessage(),
            Instant.now()
        );
    }
    
    public void recordFailure(IncidentNotification notification, 
                             NotificationChannel channel, 
                             Exception error) {
        record(notification, channel, DeliveryResult.failure(error.getMessage()));
    }
    
    public List<DeliveryAttempt> getFailedDeliveries() {
        String sql = """
            SELECT * FROM notification_deliveries
            WHERE success = false AND retry_count < 3
            ORDER BY delivered_at ASC
            """;
        
        return jdbc.query(sql, new DeliveryAttemptRowMapper());
    }
}
```

## 🚀 Running the Service

### Standalone

```bash
cd nexus-platform/services/notification-service
mvn spring-boot:run
```

### Environment Variables

```bash
PAGERDUTY_API_KEY=your-pagerduty-key \
PAGERDUTY_SERVICE_ID=your-service-id \
SLACK_WEBHOOK_URL=https://hooks.slack.com/services/YOUR/WEBHOOK/URL \
mvn spring-boot:run
```

## 📊 Metrics & Monitoring

Prometheus metrics:

- `notifications_sent_total` - Total notifications by channel
- `notifications_failed_total` - Failed deliveries by channel
- `notification_delivery_duration_seconds` - Delivery latency
- `websocket_connections_active` - Active WebSocket connections
- `notification_retries_total` - Retry attempts by channel

## 🧪 Testing

### Unit Tests

```bash
mvn test
```

Test example:

```java
@SpringBootTest
class IncidentConsumerTest {
    
    @Mock
    private Consumer<IncidentNotification> notificationSink;
    
    @InjectMocks
    private IncidentConsumer consumer;
    
    @Test
    void shouldParseIncidentEvent() {
        String payload = """
            {
                "incidentId": "inc123",
                "tenantId": "tenant1",
                "severity": "CRITICAL",
                "title": "High Error Rate",
                "alertCount": 5
            }
            """;
        
        boolean result = consumer.handle(payload);
        
        assertTrue(result);
        verify(notificationSink).accept(any(IncidentNotification.class));
    }
}
```

## ✅ Current Status

**Implementation Status**: ✅ **COMPLETED (Phase 1 - Basic)**

### Implemented Features
- [x] Kafka incident consumer
- [x] Notification sink abstraction
- [x] Basic notification routing
- [x] Logging of notifications

### Planned Features
- [ ] WebSocket real-time push
- [ ] PagerDuty integration
- [ ] Slack integration
- [ ] Email delivery
- [ ] Delivery tracking & retries
- [ ] User notification preferences
- [ ] Template engine

## 🚧 Future Enhancements

- [ ] SMS notifications via Twilio
- [ ] Microsoft Teams integration
- [ ] Discord webhooks
- [ ] Custom webhook support
- [ ] Notification batching (group similar alerts)
- [ ] Quiet hours / DND mode
- [ ] Notification acknowledgment workflow
- [ ] Delivery SLA tracking

## 🐛 Troubleshooting

### Notifications Not Delivered
- Check Kafka consumer lag
- Verify external API credentials
- Review delivery tracker for failures

### WebSocket Connections Dropping
- Check load balancer timeout settings
- Verify STOMP heartbeat configuration
- Review network connectivity

### PagerDuty Incidents Not Creating
- Verify API key and service ID
- Check PagerDuty API status
- Review severity mapping

## 📚 Related Documentation

- [PagerDuty Events API v2](https://developer.pagerduty.com/docs/ZG9jOjExMDI5NTgw-events-api-v2-overview)
- [Slack Incoming Webhooks](https://api.slack.com/messaging/webhooks)
- [STOMP Protocol](https://stomp.github.io/)

## 🤝 Dependencies

### Upstream
- **Alert Engine** - Incident events

### Downstream
- **PagerDuty API** - On-call escalation
- **Slack API** - Team notifications
- **WebSocket Clients** - Dashboard updates

---

**Service Port**: 8089 (HTTP)  
**WebSocket**: `/ws/notifications` (planned)  
**Health Check**: `/actuator/health`  
**Metrics**: `/actuator/prometheus`
