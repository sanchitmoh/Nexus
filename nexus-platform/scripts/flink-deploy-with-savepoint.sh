#!/usr/bin/env bash
# Flink Job Deployment with Savepoint Protocol
# 
# This script implements the CI savepoint protocol for zero-downtime Flink job deployments.
# It creates a savepoint from the running job, stops it gracefully, then redeploys with 
# state restoration from the savepoint.
#
# Usage:
#   ./flink-deploy-with-savepoint.sh <job-class> <jar-path> [job-args...]
#
# Environment variables:
#   FLINK_HOST            - Flink JobManager REST API host (default: localhost)
#   FLINK_PORT            - Flink JobManager REST API port (default: 8081)
#   SAVEPOINT_DIR         - Savepoint storage directory (default: from flink-conf.yaml)
#   SAVEPOINT_TIMEOUT     - Timeout for savepoint creation in seconds (default: 300)
#   DEPLOYMENT_TIMEOUT    - Timeout for job deployment in seconds (default: 120)
#
# Exit codes:
#   0 - Success
#   1 - Invalid arguments
#   2 - Job not found or multiple jobs running
#   3 - Savepoint creation failed
#   4 - Job cancellation failed
#   5 - Job deployment failed
#   6 - Health check failed

set -euo pipefail

# Configuration
FLINK_HOST="${FLINK_HOST:-localhost}"
FLINK_PORT="${FLINK_PORT:-8081}"
SAVEPOINT_TIMEOUT="${SAVEPOINT_TIMEOUT:-300}"
DEPLOYMENT_TIMEOUT="${DEPLOYMENT_TIMEOUT:-120}"
FLINK_API="http://${FLINK_HOST}:${FLINK_PORT}"

# Logging
log() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*" >&2
}

error() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] ERROR: $*" >&2
}

# Argument validation
if [ $# -lt 2 ]; then
    error "Usage: $0 <job-class> <jar-path> [job-args...]"
    error "Example: $0 com.nexus.stream.metrics.MetricAggregationJob ./stream-processor.jar"
    exit 1
fi

JOB_CLASS="$1"
JAR_PATH="$2"
shift 2
JOB_ARGS=("$@")

log "=== Flink Deployment with Savepoint Protocol ==="
log "Job class: $JOB_CLASS"
log "JAR path: $JAR_PATH"
log "Flink API: $FLINK_API"

# Verify JAR exists
if [ ! -f "$JAR_PATH" ]; then
    error "JAR file not found: $JAR_PATH"
    exit 1
fi

# Find running job by main class
log "Finding running job for class: $JOB_CLASS"
JOBS_RESPONSE=$(curl -s "${FLINK_API}/jobs" || echo '{"jobs":[]}')
RUNNING_JOB_ID=""

for job_id in $(echo "$JOBS_RESPONSE" | jq -r '.jobs[]?.id // empty'); do
    JOB_DETAILS=$(curl -s "${FLINK_API}/jobs/${job_id}/config" || echo '{}')
    MAIN_CLASS=$(echo "$JOB_DETAILS" | jq -r '.["job-class"] // empty')
    
    if [ "$MAIN_CLASS" = "$JOB_CLASS" ]; then
        if [ -n "$RUNNING_JOB_ID" ]; then
            error "Multiple jobs found for class $JOB_CLASS"
            error "Job IDs: $RUNNING_JOB_ID, $job_id"
            exit 2
        fi
        RUNNING_JOB_ID="$job_id"
        log "Found running job: $RUNNING_JOB_ID"
    fi
done

# If no running job, deploy fresh
if [ -z "$RUNNING_JOB_ID" ]; then
    log "No running job found for $JOB_CLASS - deploying fresh"
    
    # Upload JAR
    log "Uploading JAR..."
    UPLOAD_RESPONSE=$(curl -s -X POST \
        -F "jarfile=@${JAR_PATH}" \
        "${FLINK_API}/jars/upload")
    JAR_ID=$(echo "$UPLOAD_RESPONSE" | jq -r '.filename' | sed 's/.*\///')
    
    if [ -z "$JAR_ID" ] || [ "$JAR_ID" = "null" ]; then
        error "JAR upload failed"
        error "Response: $UPLOAD_RESPONSE"
        exit 5
    fi
    
    log "JAR uploaded: $JAR_ID"
    
    # Run job
    log "Starting job..."
    RUN_ARGS=$(printf '%s\n' "${JOB_ARGS[@]}" | jq -R . | jq -s .)
    RUN_RESPONSE=$(curl -s -X POST \
        -H "Content-Type: application/json" \
        -d "{\"entryClass\":\"${JOB_CLASS}\",\"programArgs\":\"${JOB_ARGS[*]}\"}" \
        "${FLINK_API}/jars/${JAR_ID}/run")
    
    NEW_JOB_ID=$(echo "$RUN_RESPONSE" | jq -r '.jobid // empty')
    
    if [ -z "$NEW_JOB_ID" ] || [ "$NEW_JOB_ID" = "null" ]; then
        error "Job deployment failed"
        error "Response: $RUN_RESPONSE"
        exit 5
    fi
    
    log "Job deployed successfully: $NEW_JOB_ID"
    log "=== Deployment Complete ==="
    exit 0
fi

# Savepoint-based deployment for running job
log "Creating savepoint for job: $RUNNING_JOB_ID"
SAVEPOINT_TRIGGER_RESPONSE=$(curl -s -X POST \
    -H "Content-Type: application/json" \
    -d '{"cancel-job": false}' \
    "${FLINK_API}/jobs/${RUNNING_JOB_ID}/savepoints")

SAVEPOINT_TRIGGER_ID=$(echo "$SAVEPOINT_TRIGGER_RESPONSE" | jq -r '.["request-id"] // empty')

if [ -z "$SAVEPOINT_TRIGGER_ID" ] || [ "$SAVEPOINT_TRIGGER_ID" = "null" ]; then
    error "Failed to trigger savepoint"
    error "Response: $SAVEPOINT_TRIGGER_RESPONSE"
    exit 3
fi

log "Savepoint triggered: $SAVEPOINT_TRIGGER_ID"

# Poll for savepoint completion
SAVEPOINT_PATH=""
ELAPSED=0
POLL_INTERVAL=2

while [ $ELAPSED -lt $SAVEPOINT_TIMEOUT ]; do
    SAVEPOINT_STATUS_RESPONSE=$(curl -s "${FLINK_API}/jobs/${RUNNING_JOB_ID}/savepoints/${SAVEPOINT_TRIGGER_ID}")
    STATUS=$(echo "$SAVEPOINT_STATUS_RESPONSE" | jq -r '.status.id // empty')
    
    case "$STATUS" in
        COMPLETED)
            SAVEPOINT_PATH=$(echo "$SAVEPOINT_STATUS_RESPONSE" | jq -r '.operation.location // empty')
            log "Savepoint created: $SAVEPOINT_PATH"
            break
            ;;
        IN_PROGRESS)
            log "Savepoint in progress... (${ELAPSED}s / ${SAVEPOINT_TIMEOUT}s)"
            sleep $POLL_INTERVAL
            ELAPSED=$((ELAPSED + POLL_INTERVAL))
            ;;
        FAILED)
            error "Savepoint creation failed"
            error "Response: $SAVEPOINT_STATUS_RESPONSE"
            exit 3
            ;;
        *)
            log "Unknown savepoint status: $STATUS"
            sleep $POLL_INTERVAL
            ELAPSED=$((ELAPSED + POLL_INTERVAL))
            ;;
    esac
done

if [ -z "$SAVEPOINT_PATH" ]; then
    error "Savepoint creation timed out after ${SAVEPOINT_TIMEOUT}s"
    exit 3
fi

# Cancel job with savepoint
log "Canceling job with savepoint: $RUNNING_JOB_ID"
CANCEL_RESPONSE=$(curl -s -X PATCH \
    "${FLINK_API}/jobs/${RUNNING_JOB_ID}?mode=cancel")

# Wait for job to be canceled
ELAPSED=0
while [ $ELAPSED -lt 60 ]; do
    JOB_STATUS=$(curl -s "${FLINK_API}/jobs/${RUNNING_JOB_ID}" | jq -r '.state // empty')
    if [ "$JOB_STATUS" = "CANCELED" ] || [ "$JOB_STATUS" = "FAILED" ] || [ "$JOB_STATUS" = "" ]; then
        log "Job canceled: $RUNNING_JOB_ID"
        break
    fi
    log "Waiting for job cancellation... (${ELAPSED}s / 60s)"
    sleep 2
    ELAPSED=$((ELAPSED + 2))
done

if [ $ELAPSED -ge 60 ]; then
    error "Job cancellation timed out"
    exit 4
fi

# Upload new JAR
log "Uploading new JAR..."
UPLOAD_RESPONSE=$(curl -s -X POST \
    -F "jarfile=@${JAR_PATH}" \
    "${FLINK_API}/jars/upload")
JAR_ID=$(echo "$UPLOAD_RESPONSE" | jq -r '.filename' | sed 's/.*\///')

if [ -z "$JAR_ID" ] || [ "$JAR_ID" = "null" ]; then
    error "JAR upload failed"
    error "Response: $UPLOAD_RESPONSE"
    exit 5
fi

log "JAR uploaded: $JAR_ID"

# Deploy job with savepoint restoration
log "Deploying job with savepoint restoration..."
RUN_RESPONSE=$(curl -s -X POST \
    -H "Content-Type: application/json" \
    -d "{\"entryClass\":\"${JOB_CLASS}\",\"programArgs\":\"${JOB_ARGS[*]}\",\"savepointPath\":\"${SAVEPOINT_PATH}\",\"allowNonRestoredState\":false}" \
    "${FLINK_API}/jars/${JAR_ID}/run")

NEW_JOB_ID=$(echo "$RUN_RESPONSE" | jq -r '.jobid // empty')

if [ -z "$NEW_JOB_ID" ] || [ "$NEW_JOB_ID" = "null" ]; then
    error "Job deployment failed"
    error "Response: $RUN_RESPONSE"
    exit 5
fi

log "Job deployed successfully: $NEW_JOB_ID"

# Wait for job to reach RUNNING state
log "Waiting for job to start..."
ELAPSED=0
while [ $ELAPSED -lt $DEPLOYMENT_TIMEOUT ]; do
    JOB_STATUS=$(curl -s "${FLINK_API}/jobs/${NEW_JOB_ID}" | jq -r '.state // empty')
    case "$JOB_STATUS" in
        RUNNING)
            log "Job is running: $NEW_JOB_ID"
            log "=== Deployment Complete ==="
            exit 0
            ;;
        FAILED|CANCELED)
            error "Job entered terminal state: $JOB_STATUS"
            exit 6
            ;;
        *)
            log "Job status: $JOB_STATUS (${ELAPSED}s / ${DEPLOYMENT_TIMEOUT}s)"
            sleep 2
            ELAPSED=$((ELAPSED + 2))
            ;;
    esac
done

error "Job deployment health check timed out after ${DEPLOYMENT_TIMEOUT}s"
exit 6
