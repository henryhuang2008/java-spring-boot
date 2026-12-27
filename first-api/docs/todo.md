# Expense Tracker API — Implementation TODO

Use this checklist alongside the [project roadmap](expense-tracker-springboot-plan.md) and [`AGENTS.md`](../AGENTS.md). The stages describe dependency order, not a time estimate. Check an item only after reviewing the code and its behavior, including code produced with AI.

## Working Rules

- [ ] Make one small, reviewable change at a time; inspect the diff and explain what each new class or configuration setting does.
- [ ] Add tests with each endpoint or business rule, and record the command and result used to verify it.
- [ ] Keep a learning log with the request path through controller, service, and repository; relevant SQL; and one design trade-off for each stage.
- [ ] Run `./mvnw test` during development and `./mvnw verify` at each stage gate once the Maven project exists. On Windows, use `./mvnw.cmd` if needed.

## Stage 0 — Java and Spring Foundations

Work through the [Stage 0 exercise and environment notes](stage-0-foundations.md).

### Build and explore

- [x] Confirm Java 21, Docker, and PostgreSQL 17 are available locally; the Maven Wrapper will be added with the project in Stage 1.
- [x] Verify the chosen Spring Boot release and compatibility of Spring Security, Testcontainers, and `springdoc-openapi`; record versions in `pom.xml` when the project is created.
- [x] Practice Java records, generics, collections, exceptions, `Optional`, streams, `BigDecimal`, `LocalDate`, `YearMonth`, and `Instant` with small examples.
- [x] Use a disposable Spring Boot sample to trace a minimal endpoint, component scanning, bean creation, constructor injection, and configuration property binding.
- [x] Explain how a Spring proxy applies `@Transactional`, including what happens with self-invocation; verify it in the project during Stage 1.

### Stage gate

- [x] Explain why money uses `BigDecimal`, why expenses use `LocalDate`, and why account creation uses an instant in UTC.
- [x] Explain how Spring creates and injects a service without using field injection.

## Stage 1 — Project Setup, Schema, and Basic CRUD

**Complete.** See the [README](../README.md) for local setup and endpoints and the [Stage 1 code reading guide](stage-1-notes.md) for the reviewed learning concepts.

### Project and database

- [x] Generate the Java 21 Maven project with Spring Web, Spring Data JPA, Validation, PostgreSQL, and Flyway; add the Maven Wrapper.
- [x] Create local PostgreSQL configuration in `docker-compose.yml`. Keep credentials in local environment configuration rather than committed secrets.
- [x] Add `application.yml` with environment-based database settings and `spring.jpa.hibernate.ddl-auto=validate`.
- [x] Create `V1__init_schema.sql` for `users`, `categories`, `expenses`, and `budgets`, matching the roadmap schema.
- [x] Include foreign keys, required columns, positive amount checks, unique user/category and user/category/month constraints, and an index on `(user_id, expense_date)`.
- [x] Start PostgreSQL, run the app, and verify Flyway applies the migration and Hibernate validates the schema (verified with the Spring application context and Testcontainers).
- [x] Configure Surefire for `*Test.java` and Failsafe for `*IT.java`; confirm `verify` discovers integration tests.

### API implementation

- [x] Implement `User`, `Category`, and `Expense` entities with explicit relationships and `BigDecimal` amounts. Keep associations lazy where appropriate.
- [x] Create user-scoped category and expense repositories. Do not rely on a client-provided `userId`.
- [x] Add category and expense request/response records with validation; never expose entities from controllers.
- [x] Implement thin controllers and transactional services for category list/create/delete and expense create/list/detail/update/delete.
- [x] Use fixtures or a local-only development identity until authentication is implemented. Make the identity source easy to remove in Stage 3.
- [x] Reject category deletion when expenses or budgets reference it; define the returned error status and body.
- [x] Choose one currency for the project and document it in the README or API contract (USD).

### Verification and learning

- [x] Test entity mappings and the migration against PostgreSQL with Testcontainers.
- [x] Test successful CRUD, invalid amounts and fields, missing IDs, duplicate category names, and category deletion with references.
- [x] Trace one request from HTTP input through validation, controller, service, repository, SQL, and response mapping.
- [x] Explain entity states, lazy loading, transaction boundaries, and how Flyway differs from Hibernate schema generation.

## Stage 2 — API Contracts, Queries, and Budgets

**Complete.** See the [Stage 2 learning guide](stage-2-notes.md) for query traces and reviewed concepts.

### API behavior

- [x] Finish validation and centralized `ProblemDetail` handling for invalid input, missing resources, and uniqueness conflicts.
- [x] Define whether `PUT /api/expenses/{id}` replaces the full resource; document required fields and test that behavior.
- [x] Add stable sorting, a maximum page size, and optional category/date filters to `GET /api/expenses`.
- [x] Reject invalid filter values and `startDate > endDate` with `400`.
- [x] Map the `Budget` entity and implement `PUT /api/budgets/{month}/{categoryId}` with `201` for create and `200` for replace.
- [x] Validate `YYYY-MM`, positive budget limits, and category ownership before saving a budget.
- [x] Implement `GET /api/budgets/summary?month=YYYY-MM` using a user-scoped aggregate query; return spending and budget by category.
- [x] Define zero-spending and no-budget behavior in the response contract.

### Query and correctness checks

- [x] Use `[first day of month, first day of next month)` as the report range and test year rollover.
- [x] Test pagination across multiple pages, deterministic ordering, filter combinations, and empty results.
- [x] Test budget create/replace, duplicate protection, invalid month, missing category, and report totals against real PostgreSQL.
- [x] Inspect SQL for list and summary endpoints; identify an N+1 query and fix it with a suitable projection, entity graph, or fetch join.
- [x] Confirm paginated queries do not fetch-join a collection in a way that paginates in memory.
- [x] Explain the difference between `400`, `404`, and `409`, and why DTOs keep the HTTP contract separate from JPA entities.

## Stage 3 — Authentication and User Isolation

**Complete.** See the [Stage 3 learning guide](stage-3-notes.md) for the reviewed registration, login, JWT, and password migration concepts.

### Authentication

- [x] Add Spring Security and JWT resource-server support. Configure a stateless `SecurityFilterChain`.
- [x] Implement `POST /api/auth/register` with validated input, normalized email, a unique email constraint, and Argon2id password hashing.
- [x] Preserve existing BCrypt logins and automatically upgrade their hashes after successful authentication.
- [x] Implement `POST /api/auth/login` to verify credentials and issue a short-lived signed access token.
- [x] Supply signing material through environment configuration; verify token signature, expiration, and invalid-token behavior.
- [x] Allow only the intended public endpoints without a token. Remove the local-only development identity from normal application behavior.

### Authorization

- [x] Resolve the authenticated user from Spring Security in services, never from a request body or query parameter.
- [x] Scope category, expense, budget, and report repository queries to that user.
- [x] Verify that an expense or budget cannot reference another user's category.
- [x] Return `404` for nonexistent and other-user resource IDs; use `401` for missing or invalid credentials.

### Verification and learning

- [x] Create two users in integration tests and exercise every read, write, delete, and summary path across users.
- [x] Test registration conflicts, wrong password, missing token, malformed token, expired token, and a valid token.
- [x] Confirm passwords and raw tokens do not appear in logs or responses beyond the login token response.
- [x] Explain authentication versus authorization, the security filter chain, JWT signature and expiry checks, and why every aggregate must also be user scoped.

## Stage 4 — Documentation, Operations, and Release Readiness

**Implementation verified.** See the [Stage 4 learning guide](stage-4-notes.md) and [README](../README.md) for runtime and verification workflows. Local clean build and Compose smoke tests passed. The GitHub Actions workflow is configured; a remote run requires a Git repository.

### Complete and document

- [x] Complete unit tests for services and budget calculations without loading Spring.
- [x] Complete Testcontainers API integration tests for migrations, validation, security, filtering, and reporting.
- [x] Document every endpoint, request/response example, status code, and bearer security scheme in OpenAPI; check Swagger UI manually.
- [x] Write a README with setup, environment variables, selected currency, migration behavior, test commands, and example API calls.

### Run as a service

- [x] Add local, test, and production profiles with typed configuration properties and no committed secrets.
- [x] Add Actuator health/readiness checks; expose only the endpoints intended for the runtime environment.
- [x] Add structured logs and request correlation IDs; inspect logs for sensitive values.
- [x] Create a multi-stage Dockerfile and run the API with PostgreSQL through Docker Compose.
- [x] Add CI that runs `./mvnw verify` and builds the application image.
- [x] From a clean source build, start the full stack, run migrations, exercise the API, run `./mvnw clean verify`, and record the results (the current workspace has no Git checkout).

### Stage gate

- [ ] Explain the difference between unit and integration tests, configuration profiles, health versus readiness, and how the containerized app starts and shuts down.
- [x] Review the full codebase against `AGENTS.md` and resolve any remaining plan or API contract mismatch.

## Optional Extensions — Choose One at a Time

- [ ] **Persistence:** Add optimistic locking to a concurrent update path and test the conflict; inspect query plans and transaction isolation. Follow the [persistence implementation plan](persistence-plan.md). add @Version field to avoid 2 transation call at the same time
- [ ] **Caching (in progress):** Redis-backed budget summary caching and a read-only benchmark are implemented. Follow the remaining tests and mixed workload in the [caching implementation plan](caching-plan.md) and [benchmark report](caching-benchmark.md).
- [ ] **Notifications (in progress):** The 90% rule, owner-scoped API, local events, and RabbitMQ outbox are implemented. Follow the remaining checks in the [notifications implementation plan](notifications-plan.md) and [notes](notifications-notes.md).
- [x] **Virtual threads:** Benchmark throughput and latency before and after enabling virtual threads, then explain the result. See [benchmark report and raw results](virtual-threads-benchmark.md).
- [ ] **Observability:** Add metrics and tracing; use a load test and a deliberate failure to investigate service behavior. Follow the [observability implementation plan](observability-plan.md).
