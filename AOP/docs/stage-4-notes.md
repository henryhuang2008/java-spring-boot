# Stage 4 verification notes

**Final command:** `mvn verify -q` — passed with 14 tests (5 unit, 9 integration), 0 failures, 0 errors, and 0 skipped.

## Checks performed

- `mvn verify` runs unit tests and integration tests with two independent PostgreSQL containers and Redis. Flyway applies the same migrations used by the local Compose stack.
- Parallel requests for one order leave one reservation and one audit event.
- Parallel requests for two orders competing for one unit leave nonnegative inventory, one reserved order, and one audit event.
- A test force-unlocks Redis after an audit insert but before database commit. A second request acquires the Redis lock; the database row lock and order state still prevent a second reservation.
- A separate Redis client holds tenant A's order lock. Tenant A receives `409`; tenant B can reserve its order with the same ID.
- A Redis pause in its own test container produces `503` without changing the order, stock, or audit table.
- A forced exception after audit insertion rolls back order, stock, and audit changes. Repeated requests and sequential tenant requests check idempotency and context cleanup.

## Log and response review

Application configuration suppresses Flyway and Hibernate startup messages that include JDBC URLs. The lock-release warning records only the exception class and does not log the lock key or token. API error details use fixed messages. The outage integration test verifies that its response does not contain Redis or JDBC URLs. Testcontainers still prints ephemeral JDBC endpoints in its own diagnostic output; these contain no credentials.

## Scope limit

The two tenant databases are configured at startup. Runtime tenant onboarding is outside this plan. Concurrency tests use one Spring Boot application with multiple request threads and a separate Redis client for the cross-client lock check.
