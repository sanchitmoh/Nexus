# Alert Engine Service

## 📋 Overview

The **Alert Engine** is the intelligent alert management core of NexusObserver, implementing CQRS (Command Query Responsibility Segregation) with event sourcing. It consumes anomaly events from Flink, correlates related alerts using DBSCAN clustering and blast radius analysis, and manages the complete alert lifecycle from creation to resolution.

## 🎯 Responsibilities

- **Alert Lifecycle Management**: Create, acknowledge, escalate, suppress, resolve alerts
- **CQRS + Event Sourcing**: Separate write (commands) and read (queries) models
- **Correlation Engine**: Group related alerts into incidents using DBSCAN + graph topology
- **Priority Queue**: Min-heap-based priority queue by severity × blast radius
- **SLO Evaluation**: Track error budgets and burn rates (2× and 10×)
- **Kafka Event Publishing**: Publish alert/incident events for downstream consumers
- **Virtual Threads**: High-concurrency processing with Java 21 Virtual Threads

## 🏗️ Architecture

```
┌──────────────────────────────────────┐
│ Kafka Topics                         │
│ - anomaly.scored.events              │
│ - alert.commands                     │
└──────────────┬───────────────────────┘
               ↓
┌──────────────────────────────────────────────────────┐
│  Alert Engine Service                                │
│  ┌────────────────────────────────────────────────┐  │
│  │ AnomalyConsumer (@KafkaListener)               │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ AlertCommandHandler (CQRS Write Side)          │  │
│  │ - CreateAlert                                  │  │
│  │ - AcknowledgeAlert                             │  │
│  │ - EscalateAlert                                │  │
│  │ - SuppressAlert                                │  │
│  │ - ResolveAlert                                 │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Event Store (Kafka + PostgreSQL)               │  │
│  │ - alert.events topic                           │  │
│  │ - alerts table (materialized view)             │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Correlation Engine (Post-Processor)            │  │
│  │ - 30s sliding window                           │  │
│  │ - Blast radius overlap (Neo4j BFS)             │  │
│  │ - DBSCAN clustering (cosine >0.85)             │  │
│  │ - Alert suppression                            │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ Priority Queue (Min-Heap)                      │  │
│  │ Priority = severity.weight() × blastRadiusSize │  │
│  └─────────────┬──────────────────────────────────┘  │
│                ↓                                      │
│  ┌────────────────────────────────────────────────┐  │
│  │ SLO Evaluator                                  │  │
│  │ - Error budget tracking                        │  │
│  │ - Burn rate detection (2×, 10×)                │  │
│  └────────────────────────────────────────────────┘  │
└──────────────┬───────────────────────────────────────┘
               ↓
┌──────────────────────────────────────┐
│ Kafka Sink Topics                    │
│ - alert.events                       │
│ - incident.events                    │
└──────────────────────────────────────┘
```

## 🔧 Technology Stack

- **Java 21** with Virtual Threads (Project Loom)
- **Spring Boot 3.4.6** with WebFlux (Reactive)
- **CQRS** pattern with event sourcing
- **Kafka 3.8** for event streaming
- **PostgreSQL** for materialized alert view
- **Neo4j** client for blast radius queries
- **Guava** for min-heap priority queue

## 📁 Project Structure

```
alert-engine/
├── src/main/java/com/nexus/alert/
│   ├── AlertEngineApplication.java           # Spring Boot entry point
│   ├── domain/
│   │   ├── AlertCommand.java                 # Command interface
│   │   ├── AlertDomainEvent.java             # Event interface
│   │   ├── AlertState.java                   # Alert aggregate
│   │   ├── AlertSeverity.java                # Enum: INFO, WARN, ERROR, CRITICAL
│   │   ├── AlertStatus.java                  # Enum: OPEN, ACKNOWLEDGED, RESOLVED
│   │   ├── IncidentState.java                # Incident aggregate
│   │   └── commands/
│   │       ├── CreateAlert.java
│   │       ├── AcknowledgeAlert.java
│   │       ├── EscalateAlert.java
│   │       ├── SuppressAlert.java
│   │       └── ResolveAlert.java
│   ├── handler/
│   │   ├── AlertCommandHandler.java          # CQRS write side
│   │   └── AlertEventHandler.java            # Event persistence
│   ├── query/
│   │   ├── AlertQueryService.java            # CQRS read side
│   │   └── AlertProjection.java              # Materialized view
│   ├── correlation/
│   │   ├── CorrelationEngine.java            # Main correlation logic
│   │   ├── CorrelationPostProcessor.java     # @Scheduled processor
│   │   ├── DbscanClusterer.java              # DBSCAN implementation
│   │   └── CosineSimilarity.java             # Vector similarity
│   ├── priority/
│   │   └── AlertPriorityQueue.java           # Min-heap implementation
│   ├── slo/
│   │   ├── SloEvaluator.java                 # Error budget logic
│   │   └── BurnRateDetector.java             # 2×/10× burn rate
│   ├── kafka/
│   │   ├── AnomalyConsumer.java              # Anomaly event consumer
│   │   ├── AlertEventPublisher.java          # Alert event producer
│   │   └── IncidentEventPublisher.java       # Incident event producer
│   └── controller/
│       └── AlertController.java              # REST API for queries
├── src/main/resources/
│   └── application.yml
└── pom.xml
```

## ⚙️ Configuration

### application.yml

```yaml
spring:
  threads:
    virtual:
      enabled: true  # Enable Virtual Threads (Java 21)
  
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: alert-engine
      auto-offset-reset: latest
    producer:
      acks: all
      retries: 3

nexus:
  correlation:
    enabled: true
    interval-ms: 30000  # 30 seconds
    window-duration-ms: 300000  # 5 minutes
    dbscan:
      cosine-threshold: 0.85
      min-points: 2
  
  slo:
    error-budget-period-days: 30
    burn-rate-2x-threshold: 2.0
    burn-rate-10x-threshold: 10.0
  
  kafka:
    topics:
      anomaly-events: anomaly.scored.events
      alert-commands: alert.commands
      alert-events: alert.events
      incident-events: incident.events
```

## 🔑 Key Components

### 1. CQRS Command Handler

Handles all alert commands:

```java
@Service
public class AlertCommandHandler {
    
    public Mono<AlertState> handle(CreateAlert command) {
        return Mono.fromCallable(() -> {
            // Create new alert aggregate
            AlertState alert = AlertState.create(
                command.alertId(),
                command.tenantId(),
                command.serviceName(),
                command.severity(),
                command.title(),
                command.description(),
                command.source()
            );
            
            // Publish domain event
            AlertCreated event = new AlertCreated(
                alert.alertId(),
                alert.tenantId(),
                alert.severity(),
                Instant.now()
            );
            eventPublisher.publish(event);
            
            return alert;
        }).subscribeOn(Schedulers.boundedElastic());
    }
    
    public Mono<AlertState> handle(AcknowledgeAlert command) {
        return alertRepository.findById(command.alertId())
            .map(alert -> {
                alert.acknowledge(command.acknowledgedBy(), command.note());
                
                AlertAcknowledged event = new AlertAcknowledged(
                    alert.alertId(),
                    command.acknowledgedBy(),
                    Instant.now()
                );
                eventPublisher.publish(event);
                
                return alert;
            });
    }
}
```

### 2. Correlation Engine

Groups related alerts using DBSCAN + blast radius:

```java
public List<IncidentEvent> correlate(List<AlertState> alerts, Instant now) {
    if (alerts.size() < 2) {
        return List.of();  // No correlation needed
    }
    
    // Step 1: Group by blast radius overlap
    List<List<AlertState>> blastRadiusGroups = 
        groupByBlastRadiusOverlap(alerts);
    
    List<IncidentEvent> incidents = new ArrayList<>();
    
    for (List<AlertState> group : blastRadiusGroups) {
        if (group.size() < 2) continue;
        
        // Step 2: DBSCAN clustering on alert embeddings
        List<List<AlertState>> clusters = 
            dbscanClusterer.cluster(group);
        
        // Step 3: Promote each cluster to an incident
        for (List<AlertState> cluster : clusters) {
            if (cluster.size() >= correlationConfig.minClusterSize()) {
                IncidentEvent incident = toIncident(
                    cluster.get(0).tenantId(),
                    cluster,
                    now
                );
                incidents.add(incident);
            }
        }
    }
    
    return incidents;
}
```

### 3. DBSCAN Clusterer

Density-based clustering on alert embeddings:

```java
public List<List<AlertState>> cluster(List<AlertState> alerts) {
    List<List<AlertState>> clusters = new ArrayList<>();
    Set<AlertState> visited = new HashSet<>();
    
    for (AlertState alert : alerts) {
        if (visited.contains(alert)) continue;
        
        List<AlertState> neighbors = neighbors(alert, alerts);
        
        if (neighbors.size() < minPoints) {
            visited.add(alert);  // Noise point
            continue;
        }
        
        // Start new cluster
        List<AlertState> cluster = new ArrayList<>();
        expand(alert, neighbors, cluster, visited, alerts);
        clusters.add(cluster);
    }
    
    return clusters;
}

private List<AlertState> neighbors(AlertState alert, List<AlertState> alerts) {
    return alerts.stream()
        .filter(other -> {
            double similarity = CosineSimilarity.calculate(
                alert.embedding(),
                other.embedding()
            );
            return similarity >= cosineThreshold;
        })
        .toList();
}
```

### 4. Priority Queue

Min-heap by priority (severity × blast radius):

```java
public class AlertPriorityQueue {
    private final PriorityQueue<AlertState> heap;
    
    public AlertPriorityQueue() {
        this.heap = new PriorityQueue<>(
            Comparator.comparingInt(this::calculatePriority).reversed()
        );
    }
    
    private int calculatePriority(AlertState alert) {
        int severityWeight = alert.severity().weight();  // 1-4
        int blastRadiusSize = alert.blastRadius().size();
        return severityWeight * blastRadiusSize;
    }
    
    public void enqueue(AlertState alert) {
        heap.offer(alert);
    }
    
    public Optional<AlertState> dequeue() {
        return Optional.ofNullable(heap.poll());
    }
    
    public AlertState peek() {
        return heap.peek();
    }
}
```

### 5. SLO Evaluator

Tracks error budgets and burn rates:

```java
public class SloEvaluator {
    
    public SloViolation evaluate(String tenantId, String serviceNameslo) {
        // Get SLO target (e.g., 99.9% uptime)
        double targetAvailability = sloConfig.getTarget(tenantId, serviceName);
        double errorBudget = 1.0 - targetAvailability;  // 0.1%
        
        // Calculate current error rate
        double currentErrorRate = calculateErrorRate(tenantId, serviceName);
        
        // Calculate burn rate
        double burnRate = currentErrorRate / errorBudget;
        
        // Check for violations
        if (burnRate >= 10.0) {
            return new SloViolation(
                tenantId,
                serviceName,
                SloViolationLevel.CRITICAL,
                "10× burn rate detected",
                burnRate
            );
        } else if (burnRate >= 2.0) {
            return new SloViolation(
                tenantId,
                serviceName,
                SloViolationLevel.WARNING,
                "2× burn rate detected",
                burnRate
            );
        }
        
        return SloViolation.none();
    }
}
```

### 6. Event Sourcing

All state changes are events:

```java
public interface AlertDomainEvent {
    String alertId();
    Instant occurredAt();
}

// Concrete events
record AlertCreated(String alertId, String tenantId, 
                   AlertSeverity severity, Instant occurredAt) 
    implements AlertDomainEvent {}

record AlertAcknowledged(String alertId, String acknowledgedBy, 
                        Instant occurredAt) 
    implements AlertDomainEvent {}

record AlertEscalated(String alertId, AlertSeverity newSeverity, 
                     Instant occurredAt) 
    implements AlertDomainEvent {}

record AlertSuppressed(String alertId, String reason, 
                      Instant occurredAt) 
    implements AlertDomainEvent {}

record AlertResolved(String alertId, String resolvedBy, 
                    Instant occurredAt) 
    implements AlertDomainEvent {}
```

## 🚀 Running the Service

### Standalone

```bash
cd nexus-platform/services/alert-engine
mvn spring-boot:run
```

### With Virtual Threads

Virtual Threads are automatically enabled via configuration:

```yaml
spring:
  threads:
    virtual:
      enabled: true
```

## 📊 Metrics & Monitoring

Prometheus metrics:

- `alerts_created_total` - Total alerts created by severity
- `alerts_correlated_total` - Alerts grouped into incidents
- `incidents_created_total` - Total incidents created
- `alerts_suppressed_total` - Suppressed alerts (noise reduction)
- `alert_processing_duration_seconds` - Command processing latency
- `correlation_duration_seconds` - Correlation engine latency
- `priority_queue_size` - Current queue size
- `slo_violations_total` - SLO violations by burn rate

## 🧪 Testing

### Unit Tests

```bash
mvn test
```

Key test classes:
- `AlertCommandHandlerTest` - CQRS command handling
- `CorrelationEngineTest` - Alert correlation logic
- `DbscanClustererTest` - DBSCAN clustering
- `SloEvaluatorTest` - Error budget calculations

## ✅ Current Status

**Implementation Status**: 🚧 **IN PROGRESS (Phase 2)**

### Implemented Features
- [x] CQRS command/query separation
- [x] Event sourcing with Kafka
- [x] Alert lifecycle management
- [x] Correlation engine with DBSCAN
- [x] Blast radius integration (Neo4j client)
- [x] Priority queue (min-heap)
- [x] Virtual Threads enabled

### In Progress
- [ ] SLO evaluator implementation
- [ ] Burn rate detection (2×, 10×)
- [ ] Alert embeddings generation
- [ ] Correlation post-processor scheduling
- [ ] REST API for alert queries

### Known Limitations
- Correlation runs in-memory (not persistent)
- No circuit breaker for Neo4j calls
- Alert embeddings hardcoded (not ML-based)
- Single-threaded correlation

## 🚧 Future Enhancements

- [ ] ML-based alert embeddings
- [ ] Distributed correlation (not single-instance)
- [ ] Alert deduplication (not just correlation)
- [ ] Dynamic thresholds based on historical patterns
- [ ] Incident root cause tagging
- [ ] Auto-resolution for transient alerts
- [ ] Alert fatigue detection

## 🐛 Troubleshooting

### High Correlation Latency
- Reduce window duration
- Increase correlation interval
- Optimize DBSCAN parameters

### Too Many Incidents Created
- Increase `cosine-threshold` (more strict)
- Increase `min-points` for DBSCAN
- Review blast radius overlap logic

### Alerts Not Correlating
- Verify alert embeddings are populated
- Check Neo4j connectivity for blast radius
- Review correlation logs

## 📚 Related Documentation

- [CQRS Pattern](https://martinfowler.com/bliki/CQRS.html)
- [Event Sourcing](https://martinfowler.com/eaaDev/EventSourcing.html)
- [DBSCAN Algorithm](https://en.wikipedia.org/wiki/DBSCAN)

## 🤝 Dependencies

### Upstream
- **Stream Processor** - Anomaly scored events
- **Neo4j Graph Service** - Blast radius queries

### Downstream
- **Notification Service** - Alert/incident delivery
- **AI Orchestrator** - Root cause investigation
- **Audit Service** - Event audit trail

---

**Service Port**: 8082 (HTTP)  
**Health Check**: `/actuator/health`  
**Metrics**: `/actuator/prometheus`  
**API**: `/api/v1/alerts/*`
