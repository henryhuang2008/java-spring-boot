# Order intake

Two independent Java 21 and Spring Boot applications process orders through Kafka.

| Folder | Purpose |
| --- | --- |
| `api` | Validates HTTP order requests and publishes to Kafka. Requires Kafka only. |
| `consumer` | Background Kafka worker that writes to PostgreSQL, retries failures, and publishes dead letters. Runs without HTTP. |
| `docs` | Architecture, operations, and historical verification |
| `infra` | Kafka provisioning and load test tools |

Each application has its own Maven build, configuration, and message classes. There is no shared Java module. Keep the order JSON contract and Kafka type mapping consistent when changing either project's entity classes. The root Maven file only builds both projects conveniently.

## Start locally

```powershell
docker compose up -d
mvn clean package
java -jar api/target/order-intake-api-0.1.0-SNAPSHOT.jar
```

In another terminal, start the worker.

```powershell
java -jar consumer/target/order-intake-consumer-0.1.0-SNAPSHOT.jar
```

The API listens on port 8080. The consumer opens no HTTP port. Each project can also build independently with `mvn -f api/pom.xml clean package` or `mvn -f consumer/pom.xml clean package`.

Submit orders to `POST /orders`. A 202 response confirms Kafka acceptance. The database write occurs later in the consumer. Retry uncertain responses with the same order ID and payload.

The simplified design removes operator HTTP endpoints, automatic backlog admission, HTTP metrics, and HTTP DLT replay. The consumer retains its centrally stored write budget, stale/zero-budget pause, idempotency, and retry/DLT processing. See [operations](docs/operations.md).
