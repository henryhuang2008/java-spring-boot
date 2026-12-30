# Order intake

Spring Boot service that accepts orders through Kafka and writes them to PostgreSQL within a fleet-wide budget.

## Project layout

| Path | Contents |
| --- | --- |
| `api/src/main/java/orderintake` | HTTP order and operator endpoints, and API application entry point |
| `consumer/src/main/java/orderintake` | Separate consumer application, Kafka listener, order write service, order repository |
| `core/src/main/java/orderintake` | Shared entities, components, configuration, producer, and budget/replay services |
| `core/src/main/resources` | Shared application configuration and Flyway migrations |
| Each module's `src/test/java` | Tests for that module |
| `infra/compose` and `infra/kafka` | Three-broker check and topic provisioning |
| `infra/load` and `infra/observability` | Load driver, alert rules, dashboard, and local alert receiver |
| `docs` | [Plan](docs/plan.md), [checklist](docs/todo.md), [runbook](docs/operations.md), and [verification](docs/verification.md) |

This layout follows the layers in `first-api`. This service uses JDBC, so `entity/OrderEntity` is a plain record for the PostgreSQL row; Flyway defines the table.

Kafka still writes the original `com.example.orderintake.OrderSubmission` type token in record headers. The consumer maps that token to `orderintake.entity.OrderSubmission`, so previously accepted records remain readable.

## Local start

```powershell
docker compose up -d
mvn clean package
java -jar api/target/order-intake-api-0.1.0-SNAPSHOT.jar
```

In a second terminal, start the consumer independently.

```powershell
java -jar consumer/target/order-intake-consumer-0.1.0-SNAPSHOT.jar
```

The API listens on port 8080 and hosts authenticated budget and replay endpoints. The consumer listens on port 8081 for health and metrics. It does not expose `POST /orders`. Only consumer processes run Kafka listeners and consume the fleet write budget. Set `SERVER_PORT` to run another consumer locally.

See [local development](docs/local-development.md) for requests, topic setup, and the three-broker check. Production sizing and monitoring deployment items remain tracked in the [checklist](docs/todo.md).
