# NexusObserver Helm Charts

## Overview

Helm charts for deploying NexusObserver platform to Kubernetes clusters.

## Charts

### 1. nexus-platform

Main umbrella chart that deploys the complete NexusObserver platform.

```bash
helm install nexus-platform ./charts/nexus-platform \
  --namespace nexus-platform \
  --create-namespace \
  --values values-production.yaml
```

### 2. Sub-Charts

Individual charts for each component:

- `ingestion-gateway` - Event ingestion service
- `clickhouse-writer` - ClickHouse writer service  
- `query-api` - Query API service
- `flink` - Apache Flink streaming
- `ai-orchestrator` - AI investigation orchestrator
- `vector-indexer` - Vector embedding indexer

## Prerequisites

- Kubernetes 1.27+
- Helm 3.12+
- StorageClass for persistent volumes
- Ingress controller (nginx recommended)

## Quick Start

### Development Environment

```bash
# Add dependencies
helm dependency update ./charts/nexus-platform

# Install with dev values
helm install nexus-dev ./charts/nexus-platform \
  --namespace nexus-dev \
  --create-namespace \
  --values values-dev.yaml

# Port forward to access services
kubectl port-forward -n nexus-dev svc/ingestion-gateway 8080:8080
kubectl port-forward -n nexus-dev svc/query-api 8081:8080
```

### Production Environment

```bash
# Create namespace
kubectl create namespace nexus-platform

# Create secrets
kubectl create secret generic nexus-secrets \
  --from-literal=kafka-password='<password>' \
  --from-literal=clickhouse-password='<password>' \
  --from-literal=postgres-password='<password>' \
  -n nexus-platform

# Install chart
helm install nexus-platform ./charts/nexus-platform \
  --namespace nexus-platform \
  --values values-production.yaml \
  --timeout 10m \
  --wait
```

## Configuration

### Global Values

```yaml
global:
  environment: production
  domain: nexusobserver.com
  storageClass: gp3
  imagePullSecrets:
    - name: nexus-registry-secret
  
  kafka:
    bootstrapServers: kafka-0.kafka-headless:9092
    replicationFactor: 3
  
  clickhouse:
    host: clickhouse-0.clickhouse-headless
    port: 9000
    database: nexus
  
  postgres:
    host: postgres-primary
    port: 5432
    database: nexus
```

### Service-Specific Values

#### Ingestion Gateway

```yaml
ingestion-gateway:
  replicaCount: 3
  resources:
    requests:
      cpu: 500m
      memory: 1Gi
    limits:
      cpu: 2000m
      memory: 2Gi
  autoscaling:
    enabled: true
    minReplicas: 3
    maxReplicas: 10
    targetCPU: 70
```

#### Flink

```yaml
flink:
  jobmanager:
    replicaCount: 1
    resources:
      requests:
        cpu: 1000m
        memory: 2Gi
  
  taskmanager:
    replicaCount: 3
    resources:
      requests:
        cpu: 2000m
        memory: 4Gi
    taskSlots: 4
  
  checkpointing:
    storageClass: gp3
    size: 50Gi
```

## Upgrading

### Zero-Downtime Upgrade

```bash
# Check diff before upgrade
helm diff upgrade nexus-platform ./charts/nexus-platform \
  --namespace nexus-platform \
  --values values-production.yaml

# Upgrade with rollback on failure
helm upgrade nexus-platform ./charts/nexus-platform \
  --namespace nexus-platform \
  --values values-production.yaml \
  --atomic \
  --timeout 10m
```

### Rollback

```bash
# List releases
helm history nexus-platform -n nexus-platform

# Rollback to previous version
helm rollback nexus-platform -n nexus-platform
```

## Monitoring

### Install Prometheus Stack

```bash
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm install prometheus prometheus-community/kube-prometheus-stack \
  --namespace monitoring \
  --create-namespace
```

### Dashboard Access

```bash
# Grafana
kubectl port-forward -n monitoring svc/prometheus-grafana 3000:80

# Flink Web UI
kubectl port-forward -n nexus-platform svc/flink-jobmanager-rest 8081:8081
```

## Troubleshooting

### Check Pod Status

```bash
kubectl get pods -n nexus-platform
kubectl logs -n nexus-platform <pod-name> --tail=100 -f
```

### Debug Failed Release

```bash
helm get manifest nexus-platform -n nexus-platform | kubectl apply --dry-run=client -f -
```

### Common Issues

1. **ImagePullBackOff**: Check image pull secrets
2. **CrashLoopBackOff**: Check logs and resource limits
3. **PVC Pending**: Verify storage class exists

## Examples

See `examples/` directory for:
- `values-dev.yaml` - Development configuration
- `values-staging.yaml` - Staging configuration
- `values-production.yaml` - Production configuration
