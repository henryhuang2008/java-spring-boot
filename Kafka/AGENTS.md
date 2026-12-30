# Project guidance for coding agents

## Current design

Read `README.md`, `docs/plan.md`, and the relevant source before changing code. `docs/plan.md` describes the current architecture. Older entries in `docs/verification.md` describe historical designs and do not authorize restoring removed features.

Maintain two independent Java 21 and Spring Boot projects.

- `api` validates `POST /orders` and publishes to Kafka. It requires Kafka only, with no PostgreSQL, Flyway, JDBC, or consumer listener dependencies.
- `consumer` runs as a background Java process with `WebApplicationType.NONE`. It handles Kafka records, PostgreSQL writes, budgets, retries, and dead letters. Keep HTTP servers, controllers, and web dependencies out of this project.
- The root `pom.xml` aggregates builds. Each project inherits directly from Spring Boot and must also build on its own.
- There is no shared `core` module. Each project owns its small message classes. Keep their JSON contracts and Kafka type mappings compatible.

Operator HTTP endpoints, automatic backlog admission, HTTP metrics, and HTTP replay were removed at the user's request. Discuss a concrete need before introducing a new application boundary or restoring those capabilities. Routine refactoring does not need a separate permission step.

## Folder conventions

Keep Java sources under each project's `src/main/java/orderintake` and tests under `src/test/java/orderintake`. Preserve the user's short base package without adding `com/example`.

| Package | Purpose |
| --- | --- |
| `controller` | API HTTP routing and request validation |
| `producer` | API Kafka publication and confirmation |
| `consumer` | Background Kafka listeners and record acknowledgment |
| `service` | Business rules, transaction boundaries, budgets, and recovery |
| `repository` | JDBC queries and mutations |
| `entity` | Order models, submission and recovery records, topic names, and header names |
| `exception` | Domain exceptions |
| `config` | Spring bean and listener configuration |
| `component` | General Spring components when needed |

Create packages when actual code needs them. Use the existing class names and constructor injection. Match tests to the package containing the behavior they test. The database model is a plain Java record because this project uses JDBC. Do not introduce JPA just to populate an entity folder.

## Behavior to preserve

- Return 202 only after Kafka confirms publication. Return 400 for invalid input and 503 for an unconfirmed send. Clients retry with the same order ID and payload.
- Keep `orderId` as the Kafka key. Preserve the existing `com.example.orderintake.OrderSubmission` header token through the configured mapping to `orderintake.entity.OrderSubmission` in both applications.
- Keep database insert and duplicate/conflict checking within the same transaction in `OrderWriteService`. PostgreSQL enforces a unique order ID. Matching payloads succeed and conflicting payloads go directly to DLT.
- Share one local permit budget across primary and retry write attempts. Allocate fleet TPS and database connections across the maximum simultaneous consumer replicas, including rollout overlap. Defaults are 50 attempted writes/s, ten connections, and two consumer replicas.
- Require a fresh positive budget before a write. Zero or more than 30 seconds without successful refresh pauses new attempts. Resume after a fresh positive refresh. Capacity waits must preserve retry counters and timestamps.
- Preserve the first retryable failure time and the one-hour recovery window. Retry delays start at two seconds and grow to five minutes. Clamp the next eligible time to the deadline. A failed write at or beyond the deadline goes to DLT. A successful delayed write still succeeds.
- Commit the source offset only after database commit or confirmed retry/DLT publication. Failed forwarding must leave the source record eligible for redelivery. Expect duplicates across crash gaps and retain database idempotency.
- Preserve payload, order ID, original Kafka location, and failure metadata when forwarding. Keep matching partition counts across primary, retry, and DLT topics.

The plan links the implementation methods and explains the known crash-window limits. Preserve applied Flyway migrations. Add a new versioned migration for schema changes, and retain existing database and Kafka records during refactoring.

## Refactoring workflow

1. Inspect dependencies, callers, configuration, serialization tokens, and tests before moving or renaming a class.
2. Keep structural changes focused. A folder move must preserve behavior. Do not remove a feature merely because the chosen structure makes it inconvenient. Explicit user requests to simplify behavior take precedence.
3. Update package declarations, imports, Spring registration, configuration class names, scripts, and documentation together. Preserve compatibility for records already in Kafka.
4. Remove old folders only after confirming they are empty. Check the resolved workspace path before recursive cleanup. Never delete database volumes or Kafka data as part of a code reorganization.
5. Run checks appropriate to the change. After package moves, use a clean build so stale compiled classes cannot hide errors. Documentation-only work needs link and consistency checks, without a Java test run.
6. Report what changed, what was verified, and any remaining limitations. Do not mark production readiness complete based only on local tests or planning defaults.

## Build and verification

Run these commands from the repository root as appropriate.

```powershell
mvn test
mvn clean package
mvn -f api/pom.xml clean package
mvn -f consumer/pom.xml clean package
```

Use the normal user-level Maven cache. Do not create a project `.m2` cache during routine builds. The root and module `target` folders are generated and excluded from Git.

For runtime checks, start local Kafka and PostgreSQL with `docker compose up -d`, then run the executables in separate terminals.

```powershell
java -jar api/target/order-intake-api-0.1.0-SNAPSHOT.jar
java -jar consumer/target/order-intake-consumer-0.1.0-SNAPSHOT.jar
```

Use the existing unit tests for write idempotency, capacity pauses, retry timing, forwarding failures, and serialization compatibility. Add tests when a behavior change or uncovered risk warrants them. When application wiring, transaction boundaries, or dependency isolation changes, use local infrastructure to check the complete order path and consumer process isolation. If infrastructure is unavailable, finish independent checks and state that limitation.

Keep local environment values and credentials out of commits and logs. Update `README.md`, `docs/plan.md`, `docs/operations.md`, or `docs/todo.md` when their documented behavior changes. Treat the earlier observability examples under `infra` as historical unless a task explicitly reconnects them.
