# Local development

Start Docker Desktop and run `docker compose up -d`. Kafka listens on localhost:9092 and PostgreSQL on localhost:5432. Topic provisioning creates the primary topic, three retry topics, and DLT with four partitions each.

Build with `mvn clean package`, or build each project independently using `mvn -f api/pom.xml clean package` and `mvn -f consumer/pom.xml clean package`.

Start the API with `java -jar api/target/order-intake-api-0.1.0-SNAPSHOT.jar`. In a second terminal, run `java -jar consumer/target/order-intake-consumer-0.1.0-SNAPSHOT.jar`. The consumer runs without a web server and applies Flyway migrations at startup.

POST `http://localhost:8080/orders` with JSON `{"orderId":"2e347947-849e-4f0c-955d-08a076db1d67","customerId":"customer-1","amount":12.50,"currency":"USD"}`. A 202 response confirms Kafka acceptance. Retry uncertain responses with the same order ID and payload.

Set `KAFKA_BOOTSTRAP_SERVERS` separately for each process. Only the consumer uses `DB_URL`, `DB_USER`, `DB_PASSWORD`, `ORDERS_RETRY_WINDOW`, `ORDERS_FLEET_CONNECTIONS`, and `ORDERS_MAX_REPLICAS`. The consumer defaults to a one-hour retry window, ten fleet connections, and two maximum processing replicas. The database initializes the fleet write budget at 50 TPS.

For a three-broker verification cluster, run `docker compose -p orderverify -f infra/compose/compose-3-brokers.yaml up -d`. Configure both applications with `KAFKA_BOOTSTRAP_SERVERS=localhost:19092,localhost:19093,localhost:19094`. Shut it down with the same Compose command and `down`.
