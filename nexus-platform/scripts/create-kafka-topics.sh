#!/usr/bin/env bash
set -euo pipefail

BOOTSTRAP_SERVERS="${NEXUS_BOOTSTRAP_SERVERS:-kafka:29092}"
REPLICATION_FACTOR="${NEXUS_REPLICATION_FACTOR:-1}"

create_topic() {
  local topic="$1"
  local partitions="$2"
  shift 2

  kafka-topics \
    --bootstrap-server "${BOOTSTRAP_SERVERS}" \
    --create \
    --if-not-exists \
    --topic "${topic}" \
    --partitions "${partitions}" \
    --replication-factor "${REPLICATION_FACTOR}" \
    "$@"
}

echo "Creating NexusObserver Kafka topics against ${BOOTSTRAP_SERVERS}"

create_topic "raw.traces" 128
create_topic "raw.metrics" 64
create_topic "raw.logs" 64
create_topic "anomaly.scored" 32
create_topic "raw.metrics.late" 16 --config retention.ms=604800000
create_topic "metrics.aggregated" 32
create_topic "alert.events" 32
create_topic "incident.events" 16
create_topic "topology.changes" 16
create_topic "raw.traces.dlq" 16 --config retention.ms=2592000000
create_topic "raw.metrics.dlq" 8 --config retention.ms=2592000000
create_topic "raw.logs.dlq" 8 --config retention.ms=2592000000

echo "Kafka topics ready"
kafka-topics --bootstrap-server "${BOOTSTRAP_SERVERS}" --list
