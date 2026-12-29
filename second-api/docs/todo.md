# FlashDeal v1 implementation checklist

This checklist follows the five stages in the [project plan](Plan.md). Each stage ends with a completion check. Run commands from the repository root. See the [glossary](GLOSSARY.md) for domain terms and the [repository guidelines](../AGENTS.md) for coding and verification conventions.

## Stage 1 — Infrastructure, Flyway, and authentication

### Build and runtime

- [x] Scaffold the Spring Boot application under `com.flashdeal` with Java 21 and both Maven Wrapper scripts. Enable Spring virtual threads.
- [x] Select compatible Spring Boot, MyBatis-Plus, and Redisson versions. Add the MyBatis-Plus pagination dependency, Flyway with MySQL support, and the Spring Security, Validation, and Data Redis dependencies.
- [x] Configure Surefire to run `*Test.java` and Failsafe to run `*IT.java` during `verify`. Add JUnit Jupiter, Mockito, and Testcontainers dependencies.
- [x] Configure Docker Compose for MySQL and Redis. Use the root `.env` for local Compose values and inject the `production` profile and internal service hostnames into the API container.
- [x] Set `local` as the default profile and import `optional:file:./.env[.properties]` only there. Keep `test` connections under Testcontainers and production values supplied through the environment.
- [x] Document settings in `.env.example` and `README.md`. Exclude private environment files from Git and Docker build contexts. Bind custom TTL, rate-limit, and JWT settings with `@ConfigurationProperties` records.

### Schema and sign-in

- [x] Add `V1__init_flashdeal_schema.sql` with `t_user`, `t_product`, and `t_order`. Verify the foreign keys, nonnegative stock check, sale-window check, unique `(user_id, product_id)` constraint, and buyer-history index. Configure MySQL sessions for UTC.
- [x] Prepare separate local and test buyers and products. Document how operators provision production accounts and products. Stage 3 will populate the Bloom filter after fixtures load.
- [x] Configure Argon2id through `DelegatingPasswordEncoder` and implement stateless JWT sign-in at `POST /api/auth/login`. Resolve the buyer ID from the validated JWT on protected routes.
- [x] Permit public product browsing and sign-in in the security configuration. Require a buyer JWT for order creation and history. Keep Swagger UI and OpenAPI available only in `local` and `test`.
- [x] **Completion check:** Apply Flyway to a fresh MySQL database, run Maven verification, and verify that seeded credentials obtain a JWT while invalid credentials return `401`. Check profile isolation and ensure sensitive values stay out of logs.

## Stage 2 — MyBatis-Plus, pagination, and order history

Depends on the migrated schema and authenticated buyer identity from Stage 1.

- [x] Add `User`, `Product`, and `Order` entities with `BaseMapper<T>` interfaces. Use `BigDecimal` for prices and order amounts.
- [x] Register `PaginationInnerInterceptor(DbType.MYSQL)` and use `Page<T>` for both paginated endpoints. Keep controller logic limited to routing, Jakarta validation, and mapping through services.
- [x] Implement public `GET /api/products` using response records that expose prices and sale windows while omitting remaining stock.
- [x] Implement `GET /api/orders/me` using the JWT buyer ID. Join orders, users, and products in `OrderMapper.xml`, filter by buyer in SQL, map to `OrderDetailVO`, and sort by creation time and ID for stable paging.
- [x] **Completion check:** With fixtures for two buyers, verify that pagination is stable, historical prices come from the recorded order amount, and each buyer sees only their own orders. Verify that unauthenticated order-history requests return `401`.

## Stage 3 — Redis product detail cache

Depends on the Redis connection and product data access from Stages 1 and 2.

- [x] Populate Redisson's `RBloomFilter` at `flashdeal:bloom:product:ids` from the fixed catalog. Wait for population to complete before rejecting a request based on a negative result.
- [x] Implement `GET /api/products/{id}`. Reject Bloom-negative IDs with `404` before querying MySQL. Use `StringRedisTemplate` to read `flashdeal:cache:product:{id}` and return `404` for the cached `NULL` sentinel.
- [x] On a cache miss, acquire `flashdeal:lock:product:{id}` and recheck the cache before querying MySQL. Release the lock after the rebuild path finishes.
- [x] Cache absent products as `NULL` for two minutes. Cache product responses as JSON using Jackson and `JavaTimeModule`, with a randomized TTL of 30–44 minutes for positive entries.
- [x] Return `503` for product detail when Redis is unavailable. Keep the paginated product list on its direct MySQL read path.
- [x] **Completion check:** Verify zero MySQL calls on Bloom negatives, one lookup on a miss that passes the Bloom check followed by cached `404`s, and one rebuild for concurrent misses on a hot product. Verify the TTLs and outage behavior.

## Stage 4 — Rate limiting, locking, and order transactions

Depends on JWT authentication, order persistence, and Redis setup from the earlier stages.

### Rate limit and lock

- [x] Apply `@RateLimit` to `POST /api/orders/seckill` with configurable defaults of three requests per five seconds. Run the interceptor after JWT authentication and before request body validation.
- [x] Use an atomic Lua script through `StringRedisTemplate` with `flashdeal:ratelimit:seckill:{buyerId}`. The first authenticated attempt starts the five-second window. Count attempts across products, including invalid payloads and duplicates, without extending the window.
- [x] Return `429` with `Retry-After` starting with the fourth attempt in a window. Return `503` when Redis is unavailable.
- [x] Acquire `flashdeal:lock:seckill:{buyerId}:{productId}` outside the transaction using a bounded wait. Return `503` if the wait expires. Release the lock in `finally` after the transactional call commits or rolls back.

### Stock and order write

- [x] Accept a validated `productId` and derive the buyer from the JWT. Run the write in a separate Spring service bean with `@Transactional(rollbackFor = Exception.class)`.
- [x] Check the buyer's existing order first. Return duplicate `409` for retries within the quota, including after the sale has closed or stock has run out.
- [x] Implement the atomic stock deduction in `ProductMapper.xml`. Require stock greater than zero and a sampled database timestamp at or after opening and before closing. Use the same eligibility time to classify a rejected update, including at the sale boundaries.
- [x] Insert the order with the sale price recorded as its order amount. Roll back the deduction on insert failure. Map a violation of the buyer/product uniqueness constraint to duplicate `409` after rollback.
- [x] Return `201` after commit. Map domain errors to RFC 7807 `ProblemDetail`, including `404` for an unknown product and distinct `409` problem types for duplicate, not started, ended, and sold out.
- [x] **Completion check:** Verify that opening is inclusive and closing is exclusive, duplicate rejection takes precedence within the quota, a failed insert restores stock, and a lock timeout returns `503`.

## Stage 5 — Integration tests and load baseline

- [x] Run `./mvnw test` for JUnit Jupiter and Mockito unit tests covering order service rules, cache misses, and limiter behavior.
- [x] Run `./mvnw verify` for `@SpringBootTest` and `MockMvc` integration tests using Testcontainers for MySQL and Redis in the `test` profile. Cover authentication, buyer-scoped order history and its XML join, cache behavior, sale-window boundaries, rollback, and Redis outages.
- [x] In `SeckillConcurrencyIT`, start with 20 units and send 200 requests from distinct authenticated buyers using `Executors.newVirtualThreadPerTaskExecutor()`. Assert 20 `201` responses, exactly 20 persisted orders for the product, and zero remaining stock.
- [x] Run separate same-buyer scenarios to verify `409` within the quota and `429` with `Retry-After` after the quota is exhausted. Test a malformed authenticated request to confirm it consumes an attempt and verify that the next fixed window resets the quota.
- [x] Run the local smoke flow using `docker compose up -d mysql redis` and `./mvnw spring-boot:run`, or `.\mvnw.cmd spring-boot:run` in PowerShell. Verify the full container stack with `docker compose up --build -d --wait`.
- [x] Run a separate k6 or JMeter exercise with 1,000 requests against 50 units and enough distinct authenticated buyers to contend for stock. Record throughput, p95 and p99 latency, response counts by status, and final order and stock counts.
- [x] **Completion check:** `./mvnw verify` passes the inventory and order correctness checks. The load run produces a performance baseline with the test environment and fixture counts recorded.
