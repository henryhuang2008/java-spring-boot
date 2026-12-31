# Multi-tenant Stock Reservation AOP

This project implements the [multi-tenant AOP plan](docs/multitenant-order-aop-plan.md). It starts a Spring Boot 4.2.1 app, PostgreSQL databases for two tenants, Redis, Flyway migrations, Spring Security HTTP Basic, request-time tenant routing, and an order reservation API with a Redis lock and transactional audit advice.

## Prerequisites

- Java 21, Maven 3.9+, Docker Desktop
- Python 3 with `bcrypt` for generating local credentials on a fresh checkout (`python -m pip install bcrypt`)

## Start locally

1. Run `python scripts/init-local.py` once. It creates ignored `.env` and `.user-secrets.properties` files with random database and demo-user passwords. This workspace has already been initialized; the script leaves existing files untouched.
2. Run `docker compose up -d --wait` to start PostgreSQL and Redis.
3. Run `mvn spring-boot:run` from this directory.
4. Check `http://localhost:8081/actuator/health` for `UP`.
5. Authenticate at `http://localhost:8081/api/me` using `alice` or `bob`. Their passwords are in the ignored `.env` file. Alice belongs to `tenant-a`; Bob belongs to `tenant-b`. Use the same HTTP Basic credentials for the order API.

The app runs the same Flyway migrations on both databases at startup. Hibernate validates the mapped schema against tenant A during startup. After startup, tenant database access requires validated routing context. `/api/me` reads only the configured membership list.

## API

Send `X-Tenant-Id: tenant-a` as Alice or `X-Tenant-Id: tenant-b` as Bob on order and inventory requests. Each database starts with product `1` and `10` available units.

| Endpoint | Result |
| --- | --- |
| `POST /api/orders` with `productId` and positive `quantity` | Creates a draft order. |
| `GET /api/orders/{id}` | Reads an order in the selected tenant. |
| `POST /api/orders/{id}/reserve` | Reserves stock once; repeat calls return the reserved order. |
| `GET /api/inventory/{productId}` | Reads available units. |
| `GET /api/orders/{id}/audit` | Reads reservation audit events for a tenant order. |

Missing authentication returns `401`; missing or unknown tenant returns `400`; another user's tenant returns `403`. Invalid requests and unavailable stock return problem details. A busy reservation lock returns `409`; a Redis acquisition failure returns `503`. The lock key includes the tenant and order, and Redisson renews the lease while the synchronous reservation runs. Database row conditions guard stock correctness if the lease is lost.

The reservation writes one audit event with actor, action, order ID, timestamp, and correlation ID. A no-op retry writes none. A valid `X-Correlation-Id` request header is reused; otherwise the app generates one. Audit events are committed or rolled back with the reservation.

### Reproduce the flow

Use any HTTP client with Basic authentication. Read each demo password from your local `.env` file; never put it in a committed request file. On a fresh database volume, both tenants begin with product `1` and `10` units.

| Actor and header | Request | Expected result |
| --- | --- | --- |
| Alice, `X-Tenant-Id: tenant-a` | `POST /api/orders` with JSON `{"productId":1,"quantity":2}` | `201`, draft order `1`. |
| Bob, `X-Tenant-Id: tenant-b` | `POST /api/orders` with JSON `{"productId":1,"quantity":3}` | `201`, draft order `1` in Bob's database. |
| Alice, tenant A | `POST /api/orders/1/reserve` | `200`, status `RESERVED`. |
| Alice, tenant A | Repeat `POST /api/orders/1/reserve` | `200`, same reservation; no second decrement or audit event. |
| Alice, tenant A | `GET /api/inventory/1` and `GET /api/orders/1/audit` | `8` units available and one audit event. |
| Bob, tenant B | `GET /api/inventory/1` and `GET /api/orders/1/audit` | `10` units available and no audit event. |
| Alice, `X-Tenant-Id: tenant-b` | `GET /api/orders/1` | `403`; tenant B data is not returned. |

Order and inventory calls require `X-Tenant-Id`. Database names and local ports can be changed in `.env` before the first Compose startup. Demo users and their tenant memberships are configured in `application.yml`; local password hashes are kept in `.user-secrets.properties`.

## Local settings

| Setting | Purpose |
| --- | --- |
| `API_PORT` | Local HTTP port; default `8081`. |
| `DB_HOST`, `DB_PORT`, `DB_USER`, `DB_PASSWORD` | PostgreSQL connection for both tenant databases. `DB_PASSWORD` is generated locally. |
| `TENANT_A_DB_NAME`, `TENANT_B_DB_NAME` | Database names created on a fresh Compose volume. |
| `REDIS_HOST`, `REDIS_PORT` | Redis endpoint for Redisson. |
| `REDIS_TIMEOUT`, `REDIS_RETRY_ATTEMPTS` | Redis command timeout and retry count. |
| `LOCK_WAIT`, `LOCK_WATCHDOG` | Reservation lock wait and watchdog lease renewal period. |
| `DEMO_A_PASSWORD`, `DEMO_B_PASSWORD` | Local login passwords for Alice and Bob; read from `.env`. |
| `DEMO_A_PASSWORD_HASH`, `DEMO_B_PASSWORD_HASH` | BCrypt hashes in the ignored `.user-secrets.properties` file. |

The example values and placeholders are in [.env.example](.env.example). Keep `.env` and `.user-secrets.properties` private.

## Verify and stop

- Run `mvn verify` to compile and execute the PostgreSQL and Redis integration tests. Docker must be running.
- Stop the application with `Ctrl+C`, then run `docker compose down` to stop the containers without removing the database volume.

Local ports default to API `8081`, PostgreSQL `5434`, and Redis `6380`. Edit `.env` if these ports conflict with another project. If the PostgreSQL volume already exists, changing its password in `.env` does not change the database user's existing password.
