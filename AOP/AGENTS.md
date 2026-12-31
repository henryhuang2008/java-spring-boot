# AGENTS.md — Multi-tenant Stock Reservation AOP

This repository is a Java Spring Boot order API demonstrating custom tenant routing, distributed locking, and audit logging advice. Read [docs/multitenant-order-aop-plan.md](docs/multitenant-order-aop-plan.md) before implementing. Stages 1–3 are present; Stage 4 verification remains.

## Scope

- Keep this project separate from the expense tracker in the parent directory.
- Follow the reviewed plan. Two tenant databases are configured at startup; dynamic routing selects between them per request. Runtime onboarding is outside the first version.
- Use Java 21, Maven, a verified released Spring Boot version, Spring Security, PostgreSQL, Flyway, Redis, and Testcontainers.
- Keep controllers thin, business rules in services, and persistence in repositories. Use DTO records, constructor injection, and typed configuration properties.

## Required invariants

- Authenticate the user and validate tenant membership before any tenant database access. Never trust `X-Tenant-Id` alone.
- Set routing context before the tenant transaction starts and clear it in `finally`.
- Configure and verify advice order: tenant route, lock, transaction, audit, business method.
- Prefix lock keys with tenant ID; use a bounded wait and release only when the caller owns the lock. Database checks enforce stock correctness if a lock expires.
- Write a successful reservation audit row inside the same transaction; a rollback must remove it. Do not audit no-op retries as new reservations.
- Call annotated methods through Spring proxies; self-invocation does not trigger advice.
- Use Flyway migrations and `ddl-auto=validate`. Never edit an applied migration or commit secrets.

## Verification when code exists

- Unit-test key evaluation and context cleanup.
- Integration-test tenant isolation, concurrent reservation, lock ownership, rollback, audit behavior, and advice order with PostgreSQL and Redis containers.
- Run relevant Maven checks after code changes. For documentation-only changes, check Markdown and internal consistency.
