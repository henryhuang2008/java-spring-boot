# Implementation TODO — Multi-tenant Stock Reservation

This checklist expands the four build steps in [the project plan](multitenant-order-aop-plan.md). All four stages have been verified. The final results are in [stage-4-notes.md](stage-4-notes.md).

## Stage 1 — Base application and local environment

**Outcome:** the Spring Boot app starts locally with PostgreSQL, Redis, two tenant databases, migrations, and authentication.

- [x] Generate a Java 21 Maven project using a released, compatible Spring Boot version. Add Web, Validation, Security, AOP, Data JPA, PostgreSQL, Flyway, Redis/Redisson, and test dependencies.
- [x] Add `docker-compose.yml` for PostgreSQL and Redis. Initialize separate databases for tenant A and tenant B; document ports and startup commands.
- [x] Add environment-based configuration and a safe example file. Keep database passwords and user credentials out of committed configuration.
- [x] Define tenant A and B connection settings, user-to-tenant membership, lock wait time, and pool limits with `@ConfigurationProperties`.
- [x] Add versioned Flyway migrations for `inventory`, `orders`, and `audit_event`, including primary keys, foreign keys where needed, positive quantity, nonnegative stock, and valid order status constraints.
- [x] Run the same migrations against both tenant databases at startup and use Hibernate schema validation.
- [x] Configure Spring Security HTTP Basic with local demo users and encoded passwords supplied through environment configuration.
- [x] Add a health endpoint that confirms application startup without revealing credentials or connection URLs.

**Stage check:** start the stack, authenticate a request, and confirm both tenant databases have the expected schema. Run `mvn test` after the project exists.

## Stage 2 — Tenant routing and order workflow

**Outcome:** authorized users can create, read, and reserve an order in the selected tenant database.

- [x] Validate `X-Tenant-Id` against the authenticated user's configured memberships before any tenant repository call. Reject missing, unknown, and unauthorized tenant IDs.
- [x] Implement a tenant context holder and routing `DataSource` for the two configured databases. An absent tenant context must fail clearly rather than fall back to another tenant.
- [x] Add `@TenantRoute` and its `@Around` aspect. Set the validated tenant before calling the service and clear the context in `finally` on success and failure.
- [x] Configure the tenant transaction manager and verify routing advice runs before a tenant connection is acquired.
- [x] Add entities, repositories, and DTO records for inventory and one-product orders. Seed the same product and overlapping order IDs in both tenants for an isolation test.
- [x] Implement `POST /api/orders`, `GET /api/orders/{id}`, and `GET /api/inventory/{productId}` with input validation and tenant-scoped reads.
- [x] Implement `POST /api/orders/{id}/reserve` as a transaction: move `DRAFT` to `RESERVED` and conditionally decrement available stock only when sufficient stock remains.
- [x] Make reserve idempotent for an already `RESERVED` order. Use an order state/version condition and a conditional stock update so concurrent requests cannot oversell, even without Redis.
- [x] Return `ProblemDetail` for invalid input, authentication, membership, missing resources, insufficient stock, and state conflicts.
- [x] Add integration tests for tenant isolation, unauthorized selection, successful reservation, repeated reservation, and insufficient stock.

**Stage check:** tenant A and B can use identical IDs without seeing each other's orders or stock. A reserve reduces stock exactly once, and failures leave it unchanged.

## Stage 3 — Custom lock and audit aspects

**Outcome:** the reservation method demonstrates all three annotations with explicit, verified advice order.

- [x] Add `@DistributedLock` with a key expression and bounded wait. Reject an empty or invalid evaluated key.
- [x] Implement the lock aspect with Redisson. Prefix every key with tenant ID, acquire before the transaction, release in `finally` only when the current caller owns the lock, and map contention to `409 Conflict`.
- [x] Configure Redisson lease renewal for the synchronous reservation call. Fail the request if Redis is unavailable; keep database checks as the correctness boundary.
- [x] Add a reservation result that distinguishes a new state change from an idempotent retry.
- [x] Add `@AuditedAction` and its `@Around` aspect. On a new successful reservation, persist actor, action, order ID, time, and correlation ID inside the active tenant transaction. Do not store request bodies, credentials, or lock tokens.
- [x] Add `GET /api/orders/{id}/audit`, restricted to users authorized to read that tenant's order history.
- [x] Configure and verify ordering: tenant advice `0`, lock advice `10`, transaction advice `100`, audit advice `200`, then the service method. Ensure annotated calls pass through Spring proxies.
- [x] Test lock key evaluation, tenant prefixing, owner-safe release, context cleanup, one audit event for a new reservation, no new event for a retry, and audit rollback on transaction failure.

**Stage check:** a successful reservation writes one audit row, a retry writes none, and the lock stays held until the transaction finishes.

## Stage 4 — Concurrency verification and handoff

**Outcome:** the documented API can be run and its isolation and correctness claims are backed by tests.

- [x] Use Testcontainers for PostgreSQL and Redis in integration tests; run the same migrations used locally.
- [x] Race two requests for the same order and confirm one stock decrement and one successful audit event.
- [x] Race two different orders for the last stock unit and confirm stock never becomes negative.
- [x] Simulate lock loss or expiration and confirm database state/version checks still prevent duplicate or excessive reservations.
- [x] Test Redis unavailability, lock contention, transaction rollback, and sequential requests on a reused thread to detect tenant context leaks.
- [x] Run `mvn verify` and fix failures. Record the final test command and result in the handoff.
- [x] Write `README.md` with prerequisites, environment variables, startup commands, demo users, sample requests for both tenants, expected responses, and shutdown steps.
- [x] Review logs and error responses for leaked credentials, connection URLs, request bodies, and lock tokens.

**Stage check:** a new developer can start the stack from the README, reproduce the reservation flow for both tenants, and run the full test suite.

## Final acceptance

- [x] All three annotations are exercised by the reservation path and their measured advice order matches the plan.
- [x] Tenant selection is authorized before database routing; tenant data stays isolated when IDs overlap.
- [x] Successful, repeated, concurrent, failed, and Redis-unavailable reservations behave as documented.
- [x] The README and implementation match [the project plan](multitenant-order-aop-plan.md).
