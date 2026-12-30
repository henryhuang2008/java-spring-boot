# Order intake

Spring Boot service that accepts orders through Kafka and writes them to PostgreSQL within a fleet-wide budget.

## Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/orderintake` | Application entry point |
| `.../dto` / `.../exception` | Order request data and submission conflict exception |
| `.../api` | HTTP endpoints and operator authentication |
| `.../admission` | Kafka backlog measurements and intake admission |
| `.../capacity` | Persisted fleet budget and database connection limits |
| `.../messaging` | Kafka consumers, publishing, retries, and DLT handoff |
| `.../persistence` | PostgreSQL order and replay audit stores |
| `.../replay` | Selected DLT replay and replay errors |
| `.../observability` | Application metrics |
| `src/test/java/orderintake` | Tests grouped by the same packages |
| `src/main/resources/db/migration` | Flyway migrations |
| `infra/compose` and `infra/kafka` | Three-broker check and topic provisioning |
| `infra/load` and `infra/observability` | Load driver, alert rules, dashboard, and local alert receiver |
| `docs` | [Plan](docs/plan.md), [checklist](docs/todo.md), [runbook](docs/operations.md), and [verification](docs/verification.md) |

Kafka still writes the original `com.example.orderintake.OrderSubmission` type token in record headers. The consumer maps that token to `orderintake.dto.OrderSubmission`, so previously accepted records remain readable.

## Local start

```powershell
docker compose up -d
mvn test
mvn spring-boot:run
```

See [local development](docs/local-development.md) for requests, topic setup, and the three-broker check. Production sizing and monitoring deployment items remain tracked in the [checklist](docs/todo.md).
