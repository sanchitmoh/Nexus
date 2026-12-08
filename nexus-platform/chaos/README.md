# Chaos Mesh Experiments for NexusObserver

## Overview

This directory contains Chaos Mesh experiments for validating the resilience of the NexusObserver distributed system. These tests require a Kubernetes cluster with Chaos Mesh installed.

## Prerequisites

1. **Kubernetes Cluster** (minikube, kind, or cloud provider)
2. **Chaos Mesh Installation**:
   ```bash
   curl -sSL https://mirrors.chaos-mesh.org/v2.6.0/install.sh | bash
   ```
3. **kubectl** configured to access your cluster
4. **Helm** (optional, for easier deployment)

## Experiment Categories

### 1. Network Partition Tests
- **File**: `network-partition-test.yaml`
- **Purpose**: Validate system behavior when Kafka brokers are isolated
- **Expected Behavior**: Services should detect partition, buffer events, and reconnect

### 2. Clock Skew Tests
- **File**: `clock-skew-test.yaml`
- **Purpose**: Verify watermark drift detection and correction
- **Expected Behavior**: Flink should detect clock skew and emit alerts

### 3. Kafka Leader Re-election
- **File**: `kafka-leader-reelection-test.yaml`
- **Purpose**: Validate durability during broker failover
- **Expected Behavior**: No data loss, automatic consumer rebalancing

### 4. Pod Failure Tests
- **File**: `pod-failure-test.yaml`
- **Purpose**: Test automatic recovery of stateless services
- **Expected Behavior**: Kubernetes restarts pods, circuit breakers activate

### 5. Resource Stress Tests
- **File**: `resource-stress-test.yaml`
- **Purpose**: Validate behavior under CPU/memory pressure
- **Expected Behavior**: Backpressure mechanisms engage, no OOM kills

### 6. Network Latency Tests
- **File**: `network-latency-test.yaml`
- **Purpose**: Test timeout handling and retry logic
- **Expected Behavior**: Exponential backoff, timeout alerts

### 7. Disk I/O Stress
- **File**: `disk-io-stress-test.yaml`
- **Purpose**: Validate checkpoint/savepoint behavior under I/O pressure
- **Expected Behavior**: Flink extends checkpoint timeout, no state corruption

## Running Experiments

### Individual Test

```bash
# Apply a specific experiment
kubectl apply -f chaos/network-partition-test.yaml

# Monitor the experiment
kubectl get networkchaos -n nexus-platform -w

# Check logs during chaos
kubectl logs -n nexus-platform -l app=flink-jobmanager --tail=100 -f

# Delete the experiment
kubectl delete -f chaos/network-partition-test.yaml
```

### Full Test Suite

```bash
# Run all experiments sequentially
./chaos/run-all-experiments.sh

# View results
kubectl get experiments -n nexus-platform
```

## Verification Matrix

| Scenario | Duration | Affected Components | Expected Behavior | Pass Criteria |
|----------|----------|---------------------|-------------------|---------------|
| Network partition | 2 min | Kafka, ClickHouse | Buffering, reconnect | No data loss, <5s recovery |
| Clock skew +10s | 3 min | Flink watermarks | Alert triggered | Watermark lag alert within 30s |
| Kafka leader fail | 1 min | Kafka broker-0 | Re-election, rebalance | <3s consumer reconnect |
| Pod crash (gateway) | 1 min | ingestion-gateway pod | K8s restart | <10s pod restart, circuit breaker |
| CPU stress 80% | 5 min | Flink TaskManager | Backpressure | Processing continues, throughput ≥50% |
| Network latency +500ms | 3 min | Inter-service comms | Timeout handling | No cascading failures |
| Disk I/O stress | 4 min | Flink checkpointing | Extended timeout | Checkpoint completes, no corruption |

## Observability During Chaos

### Metrics to Monitor

```bash
# Kafka consumer lag
kubectl exec -n nexus-platform kafka-0 -- kafka-consumer-groups \
  --bootstrap-server localhost:9092 \
  --group clickhouse-writer-group \
  --describe

# Flink checkpoint metrics
curl http://flink-jobmanager:8081/jobs/<job-id>/checkpoints

# ClickHouse write latency
kubectl exec -n nexus-platform clickhouse-0 -- \
  clickhouse-client --query "SELECT * FROM system.metrics WHERE metric='QueryThread'"
```

### Distributed Traces

```bash
# Query Tempo for traces during chaos window
curl -G http://tempo:3200/api/search \
  --data-urlencode 'start=2026-07-20T10:00:00Z' \
  --data-urlencode 'end=2026-07-20T10:05:00Z' \
  --data-urlencode 'tags=chaos.experiment=network-partition'
```

## Safety Guardrails

1. **Never run in production** - These experiments will cause service disruptions
2. **Namespace isolation** - All experiments target `nexus-platform` namespace
3. **Time limits** - All experiments have `duration` set (max 5 minutes)
4. **Recovery validation** - Wait 2x duration before declaring pass/fail

## Troubleshooting

### Experiment Stuck

```bash
# Force delete stuck experiment
kubectl delete networkchaos <experiment-name> -n nexus-platform --force --grace-period=0

# Check Chaos Mesh controller logs
kubectl logs -n chaos-mesh -l app.kubernetes.io/component=controller-manager
```

### Permission Errors

```bash
# Verify Chaos Mesh RBAC
kubectl get clusterrole chaos-mesh-chaos-controller-manager-cluster-level
kubectl get serviceaccount -n chaos-mesh
```

## CI/CD Integration

### GitHub Actions Example

```yaml
- name: Run Chaos Experiments
  run: |
    kubectl apply -f chaos/network-partition-test.yaml
    sleep 120
    ./scripts/verify-chaos-results.sh network-partition
```

## References

- [Chaos Mesh Documentation](https://chaos-mesh.org/docs/)
- [Principles of Chaos Engineering](https://principlesofchaos.org/)
- NexusObserver Runbooks: `../runbooks/`
