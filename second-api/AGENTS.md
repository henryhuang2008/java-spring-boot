# AGENTS.md — Java 21 & Spring Boot Coding Guidelines

This file provides instructions, architectural conventions, and verification commands for agents working on the **FlashDeal** high-concurrency flash-sale and coupon project described in `FlashDeal-Java21-SpringBoot-Project-Plan.md`.

---

## 1. Tech Stack & Runtime Environment
- **Language:** Java 21 (LTS) — use modern idioms (`record`, pattern matching, `var` where clear, `Optional`, `Stream` API) and enable Virtual Threads (`spring.threads.virtual.enabled=true`).
- **Framework:** Spring Boot 3.3+ (verify release and dependency compatibility with MyBatis-Plus and Redisson when generating the project). Use Jakarta EE `jakarta.*` APIs.
- **Database & ORM:** MySQL 8.0 with **MyBatis-Plus 3.5+** (using `BaseMapper<T>`, `PaginationInnerInterceptor`, and custom XML Mappers) and **Flyway** migrations.
- **Caching & Distributed Middleware:** Redis 7.0+ using `StringRedisTemplate` and **Redisson 3.x** (`RLock` for distributed locking, `RBloomFilter` for cache penetration defense).
- **Security:** Spring Security with stateless JWT authentication (or token-based header resolution for flash-sale user identification).
- **Build Tool:** Maven (`./mvnw`).

---

## 2. Build, Run & Test Commands
When the Maven project exists, verify code changes with the relevant commands before finishing. For documentation-only changes, review the rendered Markdown and internal consistency instead. Configure Maven Surefire for `*Test.java` and Failsafe for `*IT.java` so `verify` runs concurrency and Testcontainers integration tests.

- **Compile & check syntax:** `./mvnw test-compile`
- **Run unit tests only:** `./mvnw test`
- **Run unit, concurrency, and integration tests (including Testcontainers):** `./mvnw verify`
- **Run the application locally:** From the project root, ensure `.env` is configured, run `docker compose up -d mysql redis`, then run `./mvnw spring-boot:run` (Windows: `.\mvnw.cmd spring-boot:run`).
- **Run the full containerized stack:** `docker compose up --build -d --wait` from the project root using the same `.env`.
- **Package executable JAR:** `./mvnw clean package -DskipTests`

---

## 3. Architecture & Layering Rules
Follow strict layered separation under `src/main/java/com/flashdeal/`:

1. **`controller/` (`@RestController`)**
   - Keep controllers thin: handle HTTP routing, `@Valid` request validation, `@RateLimit` annotations, and `ResponseEntity` status codes only.
   - **NEVER** inject `Mapper` interfaces directly into controllers. Always call the `Service` layer.
   - **NEVER** accept or return MyBatis-Plus `@TableName` entity objects in controller methods. Always map to/from `dto/` Java `record` types.
2. **`service/` (`@Service`)**
   - Contains all business logic, cache orchestration, distributed locking, ownership checks, and transaction boundaries.
   - Annotate multi-step database write operations (such as deducting stock and creating an order) with `@Transactional(rollbackFor = Exception.class)`.
   - **Lock & Transaction Ordering:** Always acquire Redisson distributed locks (`RLock`) **outside** the `@Transactional` method boundary so the lock is held until after the MySQL transaction commits. Never call an `@Transactional` method internally via `this.` (self-invocation bypasses Spring AOP proxies).
   - Enforce row-level ownership for user orders and coupons. Resolve the user from trusted authentication, never an unverified client-supplied user ID in production endpoints.
3. **`mapper/` (`@Mapper` / `BaseMapper<T>`) & `resources/mapper/*.xml`**
   - Use MyBatis-Plus `BaseMapper<T>` for standard single-table CRUD and `LambdaQueryWrapper` / `LambdaUpdateWrapper` for type-safe queries.
   - Use explicit XML mappers (`OrderMapper.xml`) for multi-table `JOIN` queries (e.g., joining `t_order`, `t_user`, and `t_product` into `OrderDetailVO`) and atomic SQL updates (`UPDATE t_product SET stock = stock - 1 WHERE id = #{productId} AND stock > 0`).
   - Configure `PaginationInnerInterceptor(DbType.MYSQL)` and always use MyBatis-Plus `Page<T>` objects rather than manual `LIMIT` string concatenation.
4. **`entity/` (`@TableName`)**
   - Use `BigDecimal` for all monetary/price values (never `double` or `float`).
   - Annotate tables with `@TableName("t_...")`, primary keys with `@TableId(type = IdType.AUTO)`, and optimistic lock columns with `@Version` where appropriate.
5. **`dto/`**
   - Use immutable Java `record` types for all request and response payloads (e.g., `SeckillRequest`, `ProductResponse`, `OrderDetailVO`).
   - Place Jakarta Validation annotations (`@NotBlank`, `@NotNull`, `@Positive`) directly on request record components.
6. **`interceptor/` & `annotation/`**
   - Implement API rate limiting via a custom `@RateLimit` annotation and `HandlerInterceptor` backed by Redis atomic counters (`INCR` + `EXPIRE` or Lua scripts) to reject abusive burst traffic before hitting business services.
7. **`exception/` (`@RestControllerAdvice`)**
   - Throw domain-specific exceptions (e.g., `ResourceNotFoundException`, `OutOfStockException`, `DuplicateOrderException`, `RateLimitExceededException`) from services and interceptors.
   - Return RFC 7807 `ProblemDetail` responses from `@RestControllerAdvice` (`404` for missing/other-user resources, `409` for duplicate orders or stock conflicts, `429` for rate-limit rejections).

---

## 4. Redis Caching & Concurrency Standards
Every cached read or high-concurrency write must guard against the three core cache failure modes:

- **Cache Penetration (Non-existent IDs):**
  - Register a Redisson `RBloomFilter` on startup with valid product IDs.
  - When a database lookup returns `null` for an ID that passes the Bloom filter, cache an explicit `"NULL"` sentinel value in Redis with a short TTL (`2` minutes) so repeated queries do not hit MySQL.
- **Cache Breakdown (Hot Key Expiration):**
  - When rebuilding the cache for a hot product key on a miss, acquire a Redisson mutex lock (`lock:product:{id}`), perform a double-check on `StringRedisTemplate` after acquiring the lock, and only query MySQL if the cache is still empty.
- **Cache Avalanche (Mass Expiration / Outage):**
  - Always add randomized jitter to cache TTLs (e.g., `30 + ThreadLocalRandom.current().nextInt(15)` minutes) so keys never expire simultaneously.
  - Ensure all Redis keys follow a consistent namespace convention: `flashdeal:{domain}:{entity}:{id}` (e.g., `flashdeal:cache:product:101`, `flashdeal:lock:seckill:10:101`, `flashdeal:ratelimit:seckill:10`).
- **Serialization:** Use `StringRedisTemplate` with Jackson `ObjectMapper` (configured with `JavaTimeModule`) rather than default JDK serialization so cached values remain human-readable in Redis CLI.

---

## 5. Dependency Injection & Configuration
- **Constructor Injection Only:** Always use constructor injection (`private final` fields). Do **NOT** use `@Autowired` field injection.
- **Type-Safe Config:** Bind custom properties (rate-limit defaults, cache TTL ranges, JWT settings) using `@ConfigurationProperties` records rather than scattered `@Value` annotations.

### Default configuration workflow
- **Local profile by default:** Keep `spring.profiles.default: local` in `application.yml`. Launch the application from the project root so relative paths resolve properly.
- **Native environment file import:** Use Spring Boot's built-in config import in `application-local.yml`:

  ```yaml
  spring:
    config:
      import: "optional:file:./.env[.properties]"
  ```

- **Editable local settings:** Treat the root `.env` as the default place for environment-specific local values (MySQL host/port/credentials, Redis host/port/password, API port, JWT settings). Use unquoted `KEY=value` entries compatible with Java properties and Docker Compose.
- **New configuration:** Expose new environment-specific settings using placeholders in the applicable Spring configuration file and document them in `.env.example` and `README.md`. Keep the Docker Compose environment mapping in sync when containers require those settings.
- **Docker Compose:** Use the same root `.env` for Compose interpolation (`mysql` and `redis` services). Keep the API's internal service hostnames (`mysql`, `redis`) appropriate for its container network. The API container uses the `production` profile.
- **Test and production isolation:** Tests use the explicit `test` profile with Testcontainers connection details. Production uses the explicit `production` profile and injected environment configuration. Keep the local `.env` import confined to the local profile.
- **Secrets:** Keep `.env` and private environment variants excluded from Git and Docker build contexts. Provide `.env.example` with safe defaults and empty secret placeholders. Never log passwords, Redis credentials, or raw JWT tokens.

---

## 6. Database & Flyway Migration Rules
- Never rely on auto-DDL generation (`ddl-auto`); manage all schema changes strictly through versioned Flyway SQL scripts.
- Enforce required foreign keys, unique constraints (`UNIQUE KEY uk_user_product (user_id, product_id)` on `t_order` to guarantee one-per-user flash-sale limits at the database level), non-negative stock checks, and indexes for user order history queries.
- Every schema change requires a new versioned SQL file in `src/main/resources/db/migration/` following the naming convention:
  `V{version}__{short_description}.sql` (e.g., `V1__init_flashdeal_schema.sql`, `V2__add_coupon_tables.sql`).
- **Never** edit an existing Flyway migration file that has already been committed or applied.

---

## 7. Testing Standards
- **Unit Tests (`*Test.java`):** Test service logic, cache-miss fallback behavior, and rate-limit calculations in isolation using **JUnit Jupiter** and **Mockito** (`@ExtendWith(MockitoExtension.class)`). Do not load the Spring context for unit tests.
- **Integration & Concurrency Tests (`*IT.java`):** Test full API flows, MyBatis-Plus XML joins, Redis caching, and distributed locks using `@SpringBootTest` + `MockMvc` backed by **Testcontainers** (`@ServiceConnection` with `MySQLContainer` and `GenericContainer` for Redis).
- **Mandatory Concurrency Verification:** Include an integration test firing concurrent virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`) against `POST /api/orders/seckill` for limited stock (e.g., 200 requests for 20 items) to assert:
  1. Final `t_product.stock == 0` (zero overselling).
  2. Exactly `20` rows exist in `t_order`.
  3. Duplicate requests from the same user return `409 Conflict`.
  4. Rate-limited bursts return `429 Too Many Requests`.

---

## 8. Security & Production Checklist
- Hash new passwords with Argon2id via Spring Security's `DelegatingPasswordEncoder` and keep session management stateless (`SessionCreationPolicy.STATELESS`).
- Never log passwords, raw JWT tokens, Redis passwords, or sensitive user PII.
- Enable Swagger UI / OpenAPI only in `local` and `test` profiles; disable it in `production`.
- Restrict destructive Redis operations (`KEYS *`, `FLUSHALL`) in production code—always use `SCAN` or explicit key lookups.
