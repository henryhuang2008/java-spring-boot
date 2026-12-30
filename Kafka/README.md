# Order intake

Spring Boot service that accepts orders through Kafka and writes them to PostgreSQL within a fleet-wide budget.

## Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/orderintake` | Application entry point |
| `.../config` | HikariCP budget and Kafka listener configuration |
| `.../component` | Admission control, Kafka backlog monitoring, and metrics |
| `.../controller` | Order and operator HTTP endpoints |
| `.../service` | Order writes, admission, budgets, recovery, and replay |
| `.../repository` | JDBC access to orders, budgets, and replay audit |
| `.../entity` | The PostgreSQL order row model |
| `.../dto` | Order request and recovery metadata records |
| `.../exception` | Domain and replay errors |
| `.../security` | Operator token filter |
| `.../consumer` / `.../producer` | Kafka listeners and primary-topic publishing |
| `.../kafka` | Shared topic and recovery-header names |
| `src/test/java/orderintake` | Tests grouped by the same packages |
| `src/main/resources/db/migration` | Flyway migrations |
| `infra/compose` and `infra/kafka` | Three-broker check and topic provisioning |
| `infra/load` and `infra/observability` | Load driver, alert rules, dashboard, and local alert receiver |
| `docs` | [Plan](docs/plan.md), [checklist](docs/todo.md), [runbook](docs/operations.md), and [verification](docs/verification.md) |

This layout follows the layers in `first-api`. This service uses JDBC, so `entity/OrderEntity` is a plain record for the PostgreSQL row; Flyway defines the table.

Kafka still writes the original `com.example.orderintake.OrderSubmission` type token in record headers. The consumer maps that token to `orderintake.dto.OrderSubmission`, so previously accepted records remain readable.

## Local start

```powershell
docker compose up -d
mvn test
mvn spring-boot:run
```

See [local development](docs/local-development.md) for requests, topic setup, and the three-broker check. Production sizing and monitoring deployment items remain tracked in the [checklist](docs/todo.md).
