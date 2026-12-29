# Stage 5 load baseline

## k6 against the Compose API

The separate k6 run used the production-profile API container, MySQL 8.4 and Redis 7 in Docker Compose, and 100 virtual users on a Windows development host. Each of 1,000 iterations logged in a distinct buyer and sent one order request for a 50-unit product. Throughput counts order requests over the entire run, including login time; p95 and p99 measure only the order HTTP response.

| Measure | Result |
| --- | ---: |
| Starting stock | 50 |
| Distinct authenticated buyers | 1,000 |
| Order requests | 1,000 |
| Virtual users | 100 |
| Order throughput | 30.64 requests/second |
| p95 order response time | 3,480.21 ms |
| p99 order response time | 4,709.71 ms |
| `201 Created` | 50 |
| `409 Conflict` | 950 |
| Other responses and login failures | 0 |
| Final orders | 50 |
| Final stock | 0 |

The load script is [k6-seckill.js](../scripts/k6-seckill.js). It expects `API_BASE`, `BUYER_PREFIX`, `BUYER_PASSWORD`, and `PRODUCT_ID` environment variables. Buyers must already exist with consecutive usernames ending in `0` through `999`, and the selected product must have 50 units and an open sale window. The raw k6 summary is saved locally as `target/k6-summary.json`.

The temporary buyers, products, and orders used for this run were removed after the database counts were checked.

## Automated HTTP and concurrency checks

The repeatable automated load exercise runs in `SeckillConcurrencyIT` during `./mvnw verify`. It starts a Spring Boot server on a random localhost port and sends real HTTP requests with Java `HttpClient` and virtual threads. MySQL 8.4 and Redis 7 run in Testcontainers under the `test` profile. The measured run used Java 21.0.13.1 on a Windows development host.

| Measure | Result |
| --- | ---: |
| Starting stock | 50 |
| Distinct authenticated buyers | 1,000 |
| Order requests | 1,000 |
| Concurrency | 10 batches of 100 |
| Throughput | 105.22 requests/second |
| p95 response time | 1,896.88 ms |
| p99 response time | 2,362.47 ms |
| `201 Created` | 50 |
| `409 Conflict` | 950 |
| Final orders | 50 |
| Final stock | 0 |

These are local HTTP results, including the Spring web server and containerized middleware. Throughput and latency will vary with host resources. The pass criteria are the status counts, 50 persisted orders, and zero remaining stock. Each request uses a distinct signed buyer token, so the per-buyer rate limit does not distort inventory contention.

The same integration class also sends 200 concurrent MockMvc requests from distinct buyers for 20 units and asserts 20 successes, 180 stock conflicts, exactly 20 orders, and zero stock. `SeckillOrderIT` covers same-buyer duplicate and rate-limit responses, malformed attempts, and fixed-window reset. The load test writes fresh raw metrics to `target/seckill-load-baseline.json` after each `verify` run.
