#!/bin/bash

set -e

NAMESPACE="nexus-platform"
CHAOS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "=== NexusObserver Chaos Mesh Experiment Suite ==="
echo "Namespace: $NAMESPACE"
echo "Starting at: $(date)"
echo ""

# Check prerequisites
echo "Checking prerequisites..."
if ! kubectl get namespace chaos-mesh >/dev/null 2>&1; then
  echo "ERROR: Chaos Mesh is not installed. Install it with:"
  echo "  curl -sSL https://mirrors.chaos-mesh.org/v2.6.0/install.sh | bash"
  exit 1
fi

if ! kubectl get namespace "$NAMESPACE" >/dev/null 2>&1; then
  echo "ERROR: Namespace $NAMESPACE does not exist"
  exit 1
fi

echo "✓ Prerequisites met"
echo ""

# Function to run experiment and wait
run_experiment() {
  local name=$1
  local file=$2
  local duration=$3
  
  echo "=== Experiment: $name ==="
  echo "File: $file"
  echo "Duration: ${duration}s"
  echo ""
  
  # Apply experiment
  kubectl apply -f "$CHAOS_DIR/$file"
  
  # Wait for experiment duration + buffer
  local wait_time=$((duration + 30))
  echo "Waiting ${wait_time}s for experiment to complete..."
  sleep "$wait_time"
  
  # Check verification job (if exists)
  local verify_job=$(echo "$file" | sed 's/\.yaml$//')
  if kubectl get job "verify-$verify_job" -n "$NAMESPACE" >/dev/null 2>&1; then
    echo "Checking verification job..."
    kubectl wait --for=condition=complete --timeout=120s "job/verify-$verify_job" -n "$NAMESPACE" || {
      echo "⚠️  Verification job did not complete successfully"
      kubectl logs -n "$NAMESPACE" "job/verify-$verify_job" --tail=50
    }
  fi
  
  # Delete experiment
  kubectl delete -f "$CHAOS_DIR/$file" --ignore-not-found=true
  
  echo "✓ Experiment complete"
  echo ""
}

# Experiment matrix
declare -A EXPERIMENTS=(
  ["Network Partition"]="network-partition-test.yaml:120"
  ["Clock Skew"]="clock-skew-test.yaml:180"
  ["Kafka Leader Re-election"]="kafka-leader-reelection-test.yaml:60"
  ["Pod Failure"]="pod-failure-test.yaml:60"
  ["Resource Stress"]="resource-stress-test.yaml:300"
  ["Network Latency"]="network-latency-test.yaml:180"
  ["Disk I/O Stress"]="disk-io-stress-test.yaml:240"
)

# Run all experiments
TOTAL=${#EXPERIMENTS[@]}
CURRENT=0

for name in "${!EXPERIMENTS[@]}"; do
  CURRENT=$((CURRENT + 1))
  IFS=':' read -r file duration <<< "${EXPERIMENTS[$name]}"
  
  echo "[$CURRENT/$TOTAL] Running: $name"
  run_experiment "$name" "$file" "$duration"
  
  # Recovery period between experiments
  if [ $CURRENT -lt $TOTAL ]; then
    echo "Recovery period (60s)..."
    sleep 60
  fi
done

echo ""
echo "=== All Experiments Complete ==="
echo "Finished at: $(date)"
echo ""

# Generate summary report
echo "=== Summary Report ==="
kubectl get experiments -n "$NAMESPACE" -o wide 2>/dev/null || echo "No experiments CRD found"
echo ""

echo "Verification Jobs:"
kubectl get jobs -n "$NAMESPACE" -l experiment --no-headers | while read job rest; do
  status=$(kubectl get job "$job" -n "$NAMESPACE" -o jsonpath='{.status.conditions[0].type}' 2>/dev/null)
  echo "  $job: $status"
done

echo ""
echo "To view detailed logs for a verification job:"
echo "  kubectl logs -n $NAMESPACE job/<job-name>"
echo ""
echo "To view Chaos Mesh controller logs:"
echo "  kubectl logs -n chaos-mesh -l app.kubernetes.io/component=controller-manager --tail=100"
