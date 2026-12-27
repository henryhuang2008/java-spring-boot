# Next Extension 1 — Budget Summary Caching

**Status:** Implementation and read-only benchmark completed. Mixed read/write benchmark and broader concurrency tests remain.

**Goal:** Learn Spring Cache and Redis by measuring and improving the existing monthly budget summary endpoint while preserving accurate, user-isolated financial data.

This extension follows the [project roadmap](expense-tracker-springboot-plan.md) and [AGENTS.md](../AGENTS.md). Complete it before starting the [notifications extension](notifications-plan.md).

## 1. Baseline and workload

- [x] Inspect `BudgetService.summary` and `ExpenseRepository.sumByCategory`. Identify the SQL aggregate, budget lookup, category lookup, and authenticated-user lookup.
- [x] Use `EXPLAIN ANALYZE` against representative generated data in a disposable PostgreSQL database. Check existing indexes and record the query plan.
- [ ] Benchmark `GET /api/budgets/summary?month=YYYY-MM` without caching, using multiple users, months, and categories. The current benchmark uses one user and month.
- [ ] Record throughput, p50/p95/p99 latency, errors, and the number of SQL statements per request. The [current report](caching-benchmark.md) records HTTP metrics and a warm-hit SQL count, but needs query counts for every benchmark mode and a broader workload.

**Completion criteria:** A reproducible baseline and identified repeat-read cost. Optimize any demonstrably poor query plan before comparing the cache.

## 2. Redis and Spring Cache setup

- [x] Verify compatible versions of Spring Boot's cache and Redis starters and the Redis Docker image.
- [x] Add an optional Redis service to Docker Compose, with loopback port binding for the local application and internal networking for the containerized application.
- [x] Add `CACHE_ENABLED`, Redis host/port and summary TTL settings to `.env.example` and README. Preserve existing local credentials.
- [x] Bind typed settings with `@ConfigurationProperties`. Provide safe defaults, including a disabled cache for baseline runs.
- [x] Configure a Redis-backed Spring Cache manager with JSON serialization of immutable summary DTOs and a bounded TTL (initially five minutes).
- [x] Ensure tests can select the cache configuration independently of the local environment file.

**Completion criteria:** The service starts using Redis when enabled and can run without Redis when caching is disabled.

## 3. Cache lookup and ownership

The API endpoint and response contract stay the same.

Separate authenticated-user resolution and month validation from the cacheable summary computation so a cache hit cannot bypass authorization. Use a separate Spring bean for cache interception, avoiding proxy self-invocation.

Proposed cache key:

```text
budget-summary:v1:user:<userId>:month:<YYYY-MM>:revision:<revision>
```

Resolve `userId` from `CurrentUser` and canonicalize the month with `YearMonth`. Cache only the read-only summary DTO, including zero-spending categories.

- [x] Extract the summary computation into a dedicated service and annotate the appropriate public method with `@Cacheable`.
- [x] Confirm the first request loads PostgreSQL and stores a cache entry, and a repeated request returns the same summary without executing the aggregate again.
- [x] Verify distinct users and months produce distinct keys and results.
- [x] Define how a temporary Redis failure falls back to PostgreSQL, with bounded connection timeouts and safe logging.

## 4. Reliable invalidation

Every change that affects a cached response must invalidate the applicable data after a successful transaction.

| Operation | Logically affected summaries |
| --- | --- |
| Create expense | Expense month |
| Replace expense | Original month and new month |
| Delete expense | Expense month |
| Set or replace budget | Budget month |
| Create or delete category | All months of the category owner |

Start with a **per-user summary revision** stored in PostgreSQL. A new Flyway migration adds the revision field. Each relevant write increments that user's revision atomically inside the same transaction as the data change.

The read path includes the current revision in its Redis key. A request starting after a successful write uses a new revision and cannot reuse an old cached value. Obsolete keys expire automatically. This initially invalidates all months for that user, a deliberate simplification that covers category changes and avoids stale cache repopulation races.

- [x] Implement the revision migration and repository update without changing applied migrations.
- [x] Update all category, expense, and budget mutation paths. A rejected write preserves the previous revision. Add a separate rollback test.
- [x] Ensure summary reads have a consistent database snapshot for the revision and DTO calculation.
- [x] Verify a write by one user does not invalidate another user's cache.
- [ ] Inspect the cost of the revision lookup and consider finer per-month invalidation only if the benchmark warrants it.

```mermaid
flowchart TD
    A[Authenticated summary request] --> B[Resolve owner, month and revision]
    B --> C{Redis cache hit?}
    C -->|Yes| D[Return cached summary DTO]
    C -->|No| E[Query PostgreSQL]
    E --> F[Cache summary for this revision]
    F --> D
    G[Expense, budget or category write] --> H[Update data and owner revision]
    H --> I[Commit transaction]
    I --> B
```

## 5. Tests

- [ ] Add unit tests for summary calculations, key construction, and revision handling.
- [x] Add PostgreSQL and Redis Testcontainers integration tests using real authenticated users.
- [ ] Verify cache hits, misses, expiration, and the disabled-cache mode.
- [ ] Exercise every mutation in the invalidation table, including moving an expense between months or categories.
- [ ] Verify a rejected write and a rolled-back transaction leave cached results correct.
- [ ] Test two users with different totals, concurrent read and write behavior, and temporary Redis unavailability.
- [x] Run Maven `verify` and inspect the actual database queries. The full suite passed with 8 unit and 19 integration tests, and the benchmark query plan used the existing expense date index.

**Completion criteria:** No stale post-commit summaries, cross-user data leaks, or API contract regressions in the tested scenarios.

## 6. Benchmark and learning review

- [ ] Repeat the baseline benchmark with a cold cache and a warm cache using the same data and workload. Baseline and warm-cache rounds are recorded.
- [ ] Include a mixed read/write scenario to measure invalidation and cache hit rate during mutations.
- [ ] Report throughput, latency, errors, cache hit rate, and SQL query count. Explain the extra revision lookup cost and Redis network latency.
- [x] Recommend the default cache setting using the measured results. Keep caching disabled by default until a mixed workload is measured.
- [x] Create `docs/caching-benchmark.md`, update this plan and `todo.md`, and document the configuration in README.

### Skills to explain

- Spring Cache abstraction and the `@Cacheable` proxy.
- Redis cache keys, serialization, TTL, hits and misses.
- Cache invalidation, transaction boundaries and concurrent updates.
- Why caching must preserve authorization and user isolation.
- Why measurements need cold-cache, warm-cache, and mixed-write workloads.
