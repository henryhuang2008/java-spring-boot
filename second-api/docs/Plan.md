# FlashDeal: Java 21 & Spring Boot 3 Project Plan

## 1. Project Overview

FlashDeal v1 is a high-concurrency flash-sale ordering system. Buyers browse public products, sign in, place an order for one unit during a sale, and view their own order history. A successful order commits one unit of inventory immediately. Coupon issuance and redemption, payment, cancellation, expiry, and restocking are follow-up work.

Each product record represents one flash sale with its own price, stock, and sale window. Offering the same item again creates a new product record. A buyer can place at most one order per product. See the [glossary](GLOSSARY.md) and the [product-per-sale decision](adr/0001-one-product-per-flash-sale.md).

### Tech Stack

- Java 21 with virtual threads (`spring.threads.virtual.enabled: true`), Jakarta Validation, and Java records for API DTOs.
- Spring Boot 3.3+ with Spring MVC, Spring Security, Spring AOP, and Spring Data Redis.
- MySQL 8.0, Flyway, and MyBatis-Plus 3.5+ with `BaseMapper<T>`, `PaginationInnerInterceptor(DbType.MYSQL)`, and custom XML mappers.
- Redis 7+ with `StringRedisTemplate` for string keys and values and Lua script execution. Redisson 3.x provides `RLock` and `RBloomFilter`.
- Maven Wrapper, Docker Compose, JUnit Jupiter, Mockito, Testcontainers, and k6 or JMeter for the load exercise.

## 2. API and Request Lifecycle

| Endpoint | Access | Behavior |
| --- | --- | --- |
| `GET /api/products?page=1&size=10` | Public | Returns a paginated list with prices and sale windows. |
| `GET /api/products/{id}` | Public | Returns cached product details or `404` for an unknown product. |
| `POST /api/auth/login` | Public | Authenticates an existing account and issues a bearer JWT. |
| `POST /api/orders/seckill` | Buyer JWT | Accepts a validated `productId` and returns `201 Created` for a committed order. |
| `GET /api/orders/me` | Buyer JWT | Returns paginated order history filtered by the authenticated buyer. |

Product responses omit remaining stock. Spring Security validates the bearer JWT and supplies the buyer ID to the rate limiter and order service. Order history queries filter by that buyer ID in SQL. Controllers handle routing, validation, and response mapping through services. Request and response payloads use Java records, and the service layer owns business rules, locking, and transactions.

### Product detail and caching

1. Populate the Redis-backed Redisson Bloom filter with product IDs at startup, after the catalog is available. Local and test fixtures are loaded before population. The catalog stays fixed while the service is running. Wait for a populated filter before using negative results to reject requests.
2. Return `404` for a Bloom-negative ID without querying MySQL. For a possible match, read `flashdeal:cache:product:{id}` with `StringRedisTemplate`. A cached `NULL` sentinel also returns `404`.
3. On a cache miss, acquire `flashdeal:lock:product:{id}` with Redisson and double-check the cache. Query MySQL only if the key is still missing. Store a `NULL` sentinel for two minutes if the product is absent. For a real product, cache the response as JSON with Jackson `ObjectMapper` and `JavaTimeModule`, using a randomized TTL of 30–44 minutes.
4. Return `503 Service Unavailable` for product detail while Redis is unavailable instead of routing cache misses to MySQL. The paginated product list uses MyBatis-Plus `Page<T>` and a direct database query.

### Flash-sale order creation

1. Apply `@RateLimit(maxRequests = 3, windowSeconds = 5)` in a Spring MVC `HandlerInterceptor` after authentication and before request body validation. Use an atomic Lua script through `StringRedisTemplate` against `flashdeal:ratelimit:seckill:{buyerId}`. The first authenticated attempt opens a five-second fixed window. All authenticated seckill attempts count, including duplicates and invalid payloads, across products. Further attempts return `429 Too Many Requests` with `Retry-After` based on the remaining window. Attempts during the window leave its expiry in place.
2. Acquire `flashdeal:lock:seckill:{buyerId}:{productId}` with a bounded wait. Return `503` if Redis is unavailable or the lock cannot be acquired within the wait. Acquire the lock before invoking a separate Spring service bean annotated with `@Transactional(rollbackFor = Exception.class)`. Release the lock in `finally` after the transaction commits or rolls back.
3. In the transaction, check for an existing order first. A retry that passes rate limiting returns the duplicate-order `409` even if the sale has since closed or sold out. The buyer can confirm the order in `GET /api/orders/me`.
4. Deduct one unit with a conditional MySQL update from `ProductMapper.xml`. The condition requires `stock > 0` and `start_time <= database statement time < end_time`. Store sale times in UTC and evaluate the window with the database clock at the start of the update. An update that starts before closing can commit after closing. Classify a failed update using the eligibility time of that stock check so a later clock read cannot change the rejection reason at a sale boundary.
5. Insert the order with the sale price as its order amount. The transaction rolls back the stock deduction if the insert fails. The unique buyer/product constraint backs up the duplicate check. Map a violation of that constraint to the duplicate-order `409` after rollback.

### Error responses

Use RFC 7807 `ProblemDetail` through `@RestControllerAdvice` for domain errors and consistent security responses for missing or invalid credentials.

| Status | Condition |
| --- | --- |
| `400 Bad Request` | Invalid request payload or parameters. |
| `401 Unauthorized` | Missing or invalid authentication on a protected endpoint, or invalid sign-in credentials. |
| `404 Not Found` | Unknown product or an order resource outside the buyer's ownership. |
| `409 Conflict` | Distinct problem types for duplicate order, sale not started, sale ended, and sold out. |
| `429 Too Many Requests` | The buyer exceeded the seckill rate limit. Includes `Retry-After`. |
| `503 Service Unavailable` | Redis is unavailable for product detail or seckill, or the seckill lock wait elapsed. |

## 3. Database Schema and Flyway

Create the following tables in `src/main/resources/db/migration/V1__init_flashdeal_schema.sql`. Flyway applies the migration to the configured MySQL database. Record later schema changes in new versioned migrations.

```sql
CREATE TABLE t_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(128) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

CREATE TABLE t_product (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(128) NOT NULL,
    description VARCHAR(512),
    original_price DECIMAL(10, 2) NOT NULL,
    flash_price DECIMAL(10, 2) NOT NULL,
    stock INT NOT NULL DEFAULT 0,
    start_time DATETIME(6) NOT NULL,
    end_time DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT chk_product_stock CHECK (stock >= 0),
    CONSTRAINT chk_product_sale_window CHECK (start_time < end_time)
);

CREATE TABLE t_order (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_no VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    order_amount DECIMAL(10, 2) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_user_product (user_id, product_id),
    INDEX idx_order_user_created (user_id, created_at, id),
    CONSTRAINT fk_order_user FOREIGN KEY (user_id) REFERENCES t_user (id),
    CONSTRAINT fk_order_product FOREIGN KEY (product_id) REFERENCES t_product (id)
);
```

Map monetary values to `BigDecimal`. Use `OrderMapper.xml` to join orders, users, and products into the `OrderDetailVO` record, ordered by creation time and ID for stable pagination. Use the order amount recorded at creation for historical prices. Run MySQL sessions in UTC so application timestamps and database defaults share the same time basis.

## 4. Recommended Project Structure

```text
flashdeal/
├── .env.example
├── docker-compose.yml
├── mvnw
├── mvnw.cmd
├── pom.xml
└── src/
    ├── main/
    │   ├── java/com/flashdeal/
    │   │   ├── FlashDealApplication.java
    │   │   ├── annotation/RateLimit.java
    │   │   ├── config/                     # MyBatis-Plus, Redis, security, MVC, properties
    │   │   ├── controller/                # AuthController, ProductController, OrderController
    │   │   ├── dto/                       # Login, product, seckill, and order records
    │   │   ├── entity/                    # User, Product, Order
    │   │   ├── exception/                 # Domain exceptions and ProblemDetail mapping
    │   │   ├── interceptor/RateLimitInterceptor.java
    │   │   ├── mapper/                    # UserMapper, ProductMapper, OrderMapper
    │   │   └── service/                   # Auth, products, orders, and transactional order writes
    │   └── resources/
    │       ├── application.yml
    │       ├── application-local.yml
    │       ├── application-production.yml
    │       ├── db/migration/V1__init_flashdeal_schema.sql
    │       └── mapper/
    │           ├── OrderMapper.xml
    │           └── ProductMapper.xml
    └── test/
        ├── java/com/flashdeal/             # Unit tests and Testcontainers integration tests
        │   └── SeckillConcurrencyIT.java
        └── resources/application-test.yml
```

## 5. Phased Implementation Plan

### Phase 1: Infrastructure, Flyway, and Authentication

- Scaffold Java 21 with the Maven Wrapper and enable virtual threads. Verify compatibility across the selected Spring Boot, MyBatis-Plus, and Redisson releases. Include the Spring Web, Security, Validation, and Data Redis starters, the Boot 3 MyBatis-Plus starter and its pagination dependency, Redisson, MySQL Connector/J, and Flyway with MySQL support.
- Start MySQL and Redis with Compose and apply the Flyway schema. Use constructor injection and `@ConfigurationProperties` records for custom settings.
- Set `spring.profiles.default: local` and import `optional:file:./.env[.properties]` only in `application-local.yml`. Document environment settings in `.env.example` and `README.md`, and exclude private environment files from Git and Docker build contexts. Compose uses the root `.env` and injects production settings into the API container, which uses `mysql` and `redis` as service hostnames. Tests use the explicit `test` profile and Testcontainers connections.
- Add separate local and test fixtures. Operators provision production accounts and products ahead of startup. Use Argon2id through a Spring Security `DelegatingPasswordEncoder` and stateless JWT authentication. Keep Swagger UI and OpenAPI enabled only in `local` and `test`. Exclude passwords, tokens, Redis credentials, and sensitive personal data from logs.

### Phase 2: MyBatis-Plus, Pagination, and Order History

- Implement the three `BaseMapper<T>` interfaces and register `PaginationInnerInterceptor(DbType.MYSQL)`. Use MyBatis-Plus `Page<T>` for the public product list and the buyer's order history.
- Implement `GET /api/products` and the buyer-scoped join for `GET /api/orders/me`. Map query results to record DTOs without serializing entity objects.

### Phase 3: Redis Product Caching

- Implement the startup Bloom filter, two-minute `NULL` sentinel, and double-checked Redisson cache rebuild for `GET /api/products/{id}`. Apply TTL jitter to positive cache entries and verify the `503` behavior during outages.
- Use the `flashdeal` namespace for Redis keys, including `flashdeal:bloom:product:ids`. Use explicit key lookups or `SCAN` when enumerating keys.

### Phase 4: Rate Limiting, Distributed Locks, and Order Transactions

- Implement the per-buyer rate limit and `Retry-After`, the bounded Redisson lock, and the separate transactional order service for `POST /api/orders/seckill`.
- Implement the guarded stock update in `ProductMapper.xml`, the order insert, and the domain-specific error responses. Verify rollback, duplicate precedence, and both sale-window boundaries.

### Phase 5: Verification and Load Testing

- Run JUnit Jupiter and Mockito `*Test.java` unit tests with Surefire via `./mvnw test`. Cover service behavior, cache misses, and rate-limit handling without loading Spring.
- Run `*IT.java` integration tests with Failsafe via `./mvnw verify`. Use `@SpringBootTest`, `MockMvc`, and Testcontainers with `@ServiceConnection` for MySQL and Redis. Verify sign-in, buyer-scoped order history and its XML join, sale-window eligibility, transaction rollback, Redis outages, and distributed locking.
- In `SeckillConcurrencyIT`, send 200 requests from distinct authenticated buyers using `Executors.newVirtualThreadPerTaskExecutor()` against a product with 20 units. Assert 20 successful orders, exactly 20 persisted rows for that product, and final stock of zero. Use separate same-buyer scenarios to verify a duplicate `409` within the quota and a `429` with `Retry-After` after the quota is exhausted.
- Verify that Bloom-negative IDs make zero MySQL queries. For an absent ID that passes the Bloom check, verify that the first lookup writes `NULL` and repeat lookups within its TTL skip MySQL. Verify that concurrent misses for a hot key share a single cache rebuild.
- Run the separate 1,000-request exercise against a product with 50 units using k6 or JMeter. Use enough distinct authenticated buyers to exercise inventory contention. Record throughput, p95 and p99 response times, response counts by status, and final order and stock counts. Use the run as a performance baseline. Inventory and order correctness are pass/fail checks in `./mvnw verify`.

## 6. Key Interview Talking Points

1. **Why acquire the Redisson lock outside the transactional method?** The lock covers transaction completion, so the next request can see the committed order before checking for a duplicate.
2. **Why combine rate limits, a per-buyer/product lock, and database constraints?** Rate limits reduce incoming bursts, the lock serializes competing attempts by the same buyer, and the conditional update and unique constraint protect inventory and order uniqueness in MySQL.
3. **Why use Java 21 virtual threads?** They reduce the overhead of many requests waiting on network I/O. The database connection pool and Redis still bound the work the system can sustain.
