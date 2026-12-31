# Spring Boot AOP Project: Multi-tenant Stock Reservation

## Current status

All four stages are implemented. The API routes authenticated requests between two configured PostgreSQL tenant databases, reserves stock with a tenant-scoped Redis lock, and records successful reservations in the same transaction. The final `mvn verify -q` run passed **14 tests**: 5 unit and 9 integration tests, with no failures.

Start with the [README](../README.md) to run the app. See the [completed checklist](todo.md) for stage-by-stage work and [Stage 4 notes](stage-4-notes.md) for concurrency, lock-loss, and Redis-outage verification.

## Goal

Build one small, runnable order API that demonstrates three custom annotations with `@Around` advice:

- `@TenantRoute` selects a PostgreSQL database for the current request.
- `@DistributedLock` prevents two application instances from reserving the same order at once.
- `@AuditedAction` records a successful reservation in the same transaction as the order change.

The business scenario is a SaaS inventory service with two businesses, **tenant A** and **tenant B**. Each has its own database. Both can have an order with ID `1` without sharing data or lock keys.

## Scope

The app has two tenants configured at startup. **Dynamic routing means choosing the database for each authenticated request.** Runtime tenant onboarding, a control-plane database, complex order lines, and payment processing are outside this version.

The implementation uses Java 21, Maven, Spring Boot 4.2.1, Spring Web, Spring Security, Spring Data JPA, PostgreSQL, Flyway, Redis with Redisson, and Testcontainers.

## One workflow

1. An authenticated user sends `X-Tenant-Id` and creates a draft order for one product and quantity.
2. The server checks the user's allowed tenants before selecting a database. For the demo, users and tenant membership are seeded in configuration; Spring Security HTTP Basic keeps local setup small.
3. `POST /api/orders/{id}/reserve` runs through tenant routing, a tenant-scoped Redis lock, a database transaction, and audit advice.
4. The transaction reserves stock only if enough remains, changes the order from `DRAFT` to `RESERVED`, and inserts one audit event.
5. Calling reserve again returns the existing result without changing stock or creating another event.

## Data model

Each tenant database has the same Flyway-managed schema:

| Table | Minimum fields |
| --- | --- |
| `inventory` | `product_id`, `available`, with a nonnegative constraint |
| `orders` | `id`, `product_id`, `quantity`, `status`, `created_by`, version |
| `audit_event` | `id`, `actor_id`, `action`, `order_id`, `occurred_at`, correlation ID |

The reservation uses a conditional inventory update (`available >= quantity`) and an order state/version check in one transaction. Those database checks prevent overselling even if a Redis lock expires. Flyway manages both tenant databases; JPA uses `ddl-auto=validate`.

## Annotation behavior and order

| Annotation | Behavior |
| --- | --- |
| `@TenantRoute` | Read the validated tenant from request context, set routing context, call the method, then clear context in `finally`. |
| `@DistributedLock(key = "'order:' + #orderId")` | Prefix the key with tenant ID, wait briefly for a Redis lock, call the method once, then release only if the current caller still owns it. |
| `@AuditedAction(action = "ORDER_RESERVED")` | Insert an audit event only when the method reports a new successful reservation. The event participates in the order transaction. |

Configure and test this advice nesting:

```text
Authenticated request and tenant membership check
  tenant advice             order 0
    lock advice             order 10
      transaction advice    order 100
        audit advice        order 200
          reservation method
```

Tenant context exists before the transaction obtains a connection. The lock remains held through commit. A rollback also rolls back the audit row. The annotated reservation method must be called through a Spring proxy; self-invocation would bypass advice.

Use Redisson for the Redis lock and its lease renewal, while keeping the **annotation and aspect custom**. Lock acquisition has a bounded wait and returns `409 Conflict` when busy. A Redis outage fails the reservation request. Database checks remain the correctness boundary if a process pauses or loses its lease.

## API

| Endpoint | Purpose |
| --- | --- |
| `POST /api/orders` | Create a draft order. |
| `POST /api/orders/{id}/reserve` | Reserve stock and trigger all three aspects. |
| `GET /api/orders/{id}` | Read the order. |
| `GET /api/inventory/{productId}` | Read available stock. |
| `GET /api/orders/{id}/audit` | Read audit events for that order. |

Use validated request and response DTO records, thin controllers, and `ProblemDetail` errors. Reject an unknown or unauthorized tenant before tenant database access. Never log credentials, request bodies, or lock ownership tokens.

## Build steps

1. **Base app:** Maven project, Docker Compose with PostgreSQL and Redis, two tenant databases, Flyway migrations, and basic authentication with seeded tenant membership.
2. **Routing and orders:** Request validation, routing data source, draft orders, inventory reads, reservation transaction, and an isolation test for tenant A and B.
3. **Lock and audit:** Custom annotations and aspects, Redis lock, audit persistence, and explicit aspect ordering.
4. **Verification and docs:** Concurrency and rollback integration tests, README run instructions, and example API calls.

## Acceptance checks

- A user cannot access a tenant they do not belong to, and tenant A cannot see tenant B's data even when IDs overlap.
- A successful reserve reduces stock once and writes one audit row. A repeat reserve changes neither.
- Concurrent orders cannot make stock negative, including if a lock lease is lost.
- A failed transaction changes neither stock nor order status and writes no audit row.
- Tenant context is cleared after success and failure; the measured advice order matches the diagram.

## Choice to confirm during review

This version uses **request-time routing among two configured tenants**. If you need tenants to be created while the service is running, that can be a later phase with a tenant registry and connection-pool lifecycle work.
