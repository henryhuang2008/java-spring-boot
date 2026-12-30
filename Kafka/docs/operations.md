# Operations

Run the API and consumer as independent processes. The API exposes `POST /orders` on port 8080 and needs Kafka. The consumer has no HTTP port and needs Kafka and PostgreSQL. Stop the consumer to halt processing while the API continues queuing orders within Kafka retention and storage limits.

## Pause or change throughput

Update the single `order_capacity` row in PostgreSQL with `UPDATE order_capacity SET desired_tps = 20, updated_at = CURRENT_TIMESTAMP WHERE id = 1`. Each consumer refreshes every five seconds. With two configured processing slots, each receives 10 TPS. Set desired_tps to zero for a maintenance pause and restore a positive budget to resume. Positive values must be at least the configured maximum replica count. Inspect `order_capacity_applied` for each consumer's last applied budget and refresh timestamp. A refresh stale for more than 30 seconds pauses new attempts.

## Inspect processing

Use consumer logs, PostgreSQL order rows, and Kafka consumer group tools. Groups are `order-intake` and `order-intake-retry`. Check lag and broker disk space externally. The prior Prometheus/Grafana examples under infra describe the former HTTP management design and are not connected to this worker.

## Dead letters

Inspect `orders-topic-dlt` using Kafka console consumer with partition, offset, and header printing. Records retain payload, order ID, original Kafka location, and failure details. Conflicting submissions are permanent failures. The simplified design provides no replay command or endpoint. Do not change the original order ID to bypass a conflict.

## Production limits

The initial budget is 50 attempted writes/s and ten connections across at most two consumer processes. Provision retention and disk capacity from measured load and outage requirements. No automatic backlog admission check remains, so monitor Kafka storage and control incoming traffic externally when needed.
