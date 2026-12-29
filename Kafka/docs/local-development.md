# Local development

Run `docker compose up -d` from the repository root. The `topics` service creates the primary topic, three reserved retry topics, and the dead-letter topic with three partitions each. Local Kafka uses one broker, replication factor one, and minimum in-sync replicas one. PostgreSQL listens on port 5432. Start the service with `mvn spring-boot:run`. Flyway applies `V1__create_orders.sql` at startup.

Send a request with `POST http://localhost:8080/orders` and JSON like `{"orderId":"2e347947-849e-4f0c-955d-08a076db1d67","customerId":"customer-1","amount":12.50,"currency":"USD"}`. A `202 Accepted` response means Kafka confirmed the publish. If the response is uncertain or returns `503`, retry with the same order ID and payload. Validation errors return `400`.

Phase 1 provisions the database and Kafka acceptance flow. The consumer that creates orders and the retry listeners are Phase 2 and Phase 3 work. Messages accepted now remain on the primary topic until that consumer is implemented.

For a production Kafka cluster, set `BOOTSTRAP_SERVER`, `REPLICATION_FACTOR=3`, and `MIN_IN_SYNC_REPLICAS=2` when running `infra/create-topics.sh` in an Apache Kafka image. Match the cluster's external bootstrap address in `KAFKA_BOOTSTRAP_SERVERS`. The producer uses `acks=all`. Configure broker retention and storage from the measured backlog and outage window before accepting production traffic.
