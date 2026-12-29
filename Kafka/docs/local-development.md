# Local development

Run `docker compose up -d` from the repository root. The `topics` service creates the primary topic, three reserved retry topics, and the dead-letter topic with four partitions each. Local Kafka uses one broker, replication factor one, and minimum in-sync replicas one. PostgreSQL listens on port 5432. Start the service with `mvn spring-boot:run`. Flyway applies `V1__create_orders.sql` at startup.

An existing local cluster created with three partitions needs a one-time partition increase for all five order topics. Stop the application, then run `docker exec kafka-kafka-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --alter --topic TOPIC_NAME --partitions 4` for `orders-topic`, each of `orders-topic-retry-0` through `orders-topic-retry-2`, and `orders-topic-dlt`. Kafka can increase partition counts while retaining existing records. Check that every topic reports four partitions before restarting the application.

Send a request with `POST http://localhost:8080/orders` and JSON like `{"orderId":"2e347947-849e-4f0c-955d-08a076db1d67","customerId":"customer-1","amount":12.50,"currency":"USD"}`. A `202 Accepted` response means Kafka confirmed the publish. If the response is uncertain or returns `503`, retry with the same order ID and payload. Validation errors return `400`.

The primary consumer creates orders in PostgreSQL. A duplicate submission with the same `orderId` and payload leaves one row. A conflicting payload goes directly to `orders-topic-dlt`. A database failure moves the submission through the retry topics with its original Kafka coordinates and first failure timestamp in headers. The default recovery window is one hour. Set `ORDERS_RETRY_WINDOW` only when exercising a shorter local failure scenario.

Inspect a dead letter with `docker exec kafka-kafka-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic orders-topic-dlt --from-beginning --max-messages 1 --property print.key=true --property print.headers=true`. The retry consumers use the `order-intake-retry` group and share the same local write budget as the primary consumer.

The consumer uses the earliest available offset when its group has no committed position. Set `ORDERS_FLEET_TPS`, `ORDERS_FLEET_CONNECTIONS`, and `ORDERS_MAX_REPLICAS` before starting the service. The defaults are 50 attempted writes per second, 10 connections, and a maximum of two simultaneous replicas, including rollout overlap. Each replica receives the integer quotient of the fleet budgets divided by that value. Budget values smaller than the replica count prevent startup.

For a production Kafka cluster, set `BOOTSTRAP_SERVER`, `REPLICATION_FACTOR=3`, and `MIN_IN_SYNC_REPLICAS=2` when running `infra/create-topics.sh` in an Apache Kafka image. Match the cluster's external bootstrap address in `KAFKA_BOOTSTRAP_SERVERS`. The producer uses `acks=all`. Configure broker retention and storage from the measured backlog and outage window before accepting production traffic.

Set `ORDERS_ADMISSION_OPEN=false` before starting the service to return a retryable `503` for new submissions. This is a manual intake switch. Phase 4 adds automatic admission based on Kafka headroom.

For the three-broker durability check, run `docker compose -p orderverify -f infra/compose-3-brokers.yaml up -d` and start the service with `KAFKA_BOOTSTRAP_SERVERS=localhost:19092,localhost:19093,localhost:19094`. The verification cluster provisions replication factor three and a minimum of two in-sync replicas. After testing, run `docker compose -p orderverify -f infra/compose-3-brokers.yaml down`.
