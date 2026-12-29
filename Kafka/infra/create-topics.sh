#!/usr/bin/env bash
set -euo pipefail

bootstrap_server="${BOOTSTRAP_SERVER:?BOOTSTRAP_SERVER is required}"
partitions="${PARTITIONS:-4}"
replication_factor="${REPLICATION_FACTOR:-3}"
min_in_sync_replicas="${MIN_IN_SYNC_REPLICAS:-2}"

for topic in orders-topic orders-topic-retry-0 orders-topic-retry-1 orders-topic-retry-2 orders-topic-dlt; do
  /opt/kafka/bin/kafka-topics.sh \
    --bootstrap-server "$bootstrap_server" \
    --create --if-not-exists \
    --topic "$topic" \
    --partitions "$partitions" \
    --replication-factor "$replication_factor" \
    --config "min.insync.replicas=$min_in_sync_replicas"
done
