#!/usr/bin/env bash
set -euo pipefail

bootstrap_server="${BOOTSTRAP_SERVER:?BOOTSTRAP_SERVER is required}"
partitions="${PARTITIONS:-4}"
replication_factor="${REPLICATION_FACTOR:-3}"
min_in_sync_replicas="${MIN_IN_SYNC_REPLICAS:-2}"
primary_retention_ms="${PRIMARY_RETENTION_MS:?PRIMARY_RETENTION_MS is required}"
retry_retention_ms="${RETRY_RETENTION_MS:?RETRY_RETENTION_MS is required}"
dlt_retention_ms="${DLT_RETENTION_MS:?DLT_RETENTION_MS is required}"

for topic in orders-topic orders-topic-retry-0 orders-topic-retry-1 orders-topic-retry-2 orders-topic-dlt; do
  /opt/kafka/bin/kafka-topics.sh \
    --bootstrap-server "$bootstrap_server" \
    --create --if-not-exists \
    --topic "$topic" \
    --partitions "$partitions" \
    --replication-factor "$replication_factor" \
    --config "min.insync.replicas=$min_in_sync_replicas"
done

for topic in orders-topic orders-topic-retry-0 orders-topic-retry-1 orders-topic-retry-2 orders-topic-dlt; do
  case "$topic" in
    orders-topic) retention_ms="$primary_retention_ms" ;;
    orders-topic-dlt) retention_ms="$dlt_retention_ms" ;;
    *) retention_ms="$retry_retention_ms" ;;
  esac
  /opt/kafka/bin/kafka-configs.sh --bootstrap-server "$bootstrap_server" \
    --entity-type topics --entity-name "$topic" --alter \
    --add-config "retention.ms=$retention_ms"
done
