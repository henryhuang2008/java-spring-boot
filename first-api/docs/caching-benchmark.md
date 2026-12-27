# Budget summary cache benchmark

## Setup

The benchmark ran on December 27, 2026 with Java 21, Spring Boot 4.2.1, PostgreSQL 17.12, and Redis 7 in disposable Docker containers. The server ran on the Windows host with a fixed 10-connection JDBC pool. One authenticated user had eight categories and 5,000 expenses spread across 2025. The measured endpoint was `GET /api/budgets/summary?month=2025-12`. The month contained 403 expenses. The same Java HTTP load generator and JWT were used in every round.

The order was cache disabled, enabled, enabled, disabled. Each scenario used two seconds of warm-up and four seconds of measurement with 8 or 64 concurrent workers. Enabled rounds therefore measured a warm Redis cache. This is a short local comparison and is sensitive to host load.

The PostgreSQL `EXPLAIN (ANALYZE, BUFFERS)` plan for the spending aggregate used `expenses_user_date_idx`, then a bitmap heap scan and hash aggregate. It scanned 403 rows, touched 23 shared buffers, and completed in 0.547 ms. This did not indicate a missing index for the measured query. The budget and category lookups remain separate JPA queries on cache misses.

## Results

| Concurrent workers | Cache | Mean throughput, requests/s | Mean p95 latency, ms | Errors |
| --- | --- | ---: | ---: | ---: |
| 8 | Disabled | 177.74 | 67.69 | 0 |
| 8 | Enabled | 206.73 | 68.00 | 0 |
| 64 | Disabled | 183.02 | 522.31 | 0 |
| 64 | Enabled | 267.33 | 355.56 | 0 |

These are means of two rounds per setting. At 64 workers, the warm cache increased observed throughput by about 46% and reduced p95 latency by about 32%. The 8-worker latency difference was negligible. The raw rounds, including p50 and p99, are in [the CSV](../benchmarks/results/caching-20261227-033451.csv).

Every request still loads the authenticated user from PostgreSQL and reads the summary revision from that entity. A warm cache avoids the spending aggregate, budget lookup, and category lookup. Redis adds a network operation and JSON serialization. Revision increments invalidate all months for the owner, and old Redis entries expire after five minutes. The measured workload was read-only after warm-up, so these numbers do not represent a write-heavy workload. Keep `CACHE_ENABLED=false` as the default until a representative mixed workload justifies enabling Redis operationally.

In the Redis integration test, Hibernate recorded one SQL statement for a repeated cached summary request. That statement loads the authenticated user and its revision. The aggregate and category queries were skipped.

To reproduce the local comparison, package the application and run `./benchmarks/caching.ps1` in PowerShell. The script creates a unique Compose project and deletes its containers and database volume when it exits. It uses the same authenticated HTTP load generator as the virtual threads benchmark.
