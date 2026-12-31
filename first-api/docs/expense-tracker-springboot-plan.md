# Personal Expense & Budget Tracker API — Project Roadmap & Specification

A production-oriented backend project built with **Java 21**, **Spring Boot 4.2**, and **PostgreSQL**. This is an AI-assisted capstone and a starting point for deeper Spring Boot practice. Finish each milestone by building, testing, and explaining the behavior; completing the feature list alone is not the learning goal.

## How to Use This Roadmap

- Keep a short learning log for each milestone: what you built, how a request moves through Spring, what SQL runs, and one trade-off you made.
- For every endpoint, add tests when you implement it. Include successful, invalid, unauthenticated, and cross-user cases where applicable.
- Review AI-generated changes and verify their behavior yourself. Do not mark a milestone complete until the app runs from a clean checkout, its relevant tests pass, and you can explain the concepts in **Skills to Explain** without reading the code.
- Use the Spring Boot version that is available and compatible with the chosen libraries when creating the project; record exact versions in `pom.xml` and verify compatibility before adding starters or `springdoc-openapi`.

---

## Tech Stack

- **Language:** Java 21 (LTS)
- **Framework:** Spring Boot 4.2
- **Database:** PostgreSQL 17
- **ORM & Migrations:** Spring Data JPA (Hibernate) & Flyway
- **Security:** Spring Security & Stateless JWT Authentication
- **Testing:** JUnit Jupiter (Spring Boot managed), Mockito, Spring test support & Testcontainers
- **API Documentation:** OpenAPI 3 / Swagger UI (`springdoc-openapi`)
- **Containerization:** Docker & Docker Compose

---

## Project Architecture & Folder Structure

```text
src/
├── main/
│   ├── java/com/example/expensetracker/
│   │   ├── config/          # Security, OpenAPI, and application beans
│   │   ├── controller/      # REST controllers (@RestController)
│   │   ├── dto/             # Java Records for API requests & responses
│   │   ├── entity/          # JPA entities (@Entity)
│   │   ├── exception/       # Global @RestControllerAdvice & custom exceptions
│   │   ├── repository/      # Spring Data JPA repositories
│   │   ├── security/        # Security configuration, token issuance, user identity
│   │   └── service/         # Business logic & transaction boundaries
│   └── resources/
│       ├── db/migration/    # Flyway SQL migration scripts (V1__*.sql)
│       └── application.yml  # Environment & database configuration
└── test/
    └── java/com/example/expensetracker/
        ├── integration/     # @SpringBootTest + Testcontainers tests
        └── service/         # Unit tests with JUnit Jupiter & Mockito
```

---

## Database Schema

### 1. `users`
| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Unique user identifier |
| `email` | `VARCHAR(255)` | `UNIQUE, NOT NULL` | User login email |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | Argon2id hash with algorithm identifier (legacy BCrypt supported during login) |
| `full_name` | `VARCHAR(100)` | `NOT NULL` | Display name |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` | Account creation timestamp, stored in UTC |

### 2. `categories`
| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Unique category identifier |
| `name` | `VARCHAR(100)` | `NOT NULL` | Category name (e.g., Food, Rent, Travel) |
| `user_id` | `BIGINT` | `NOT NULL, FOREIGN KEY -> users(id)` | Owner of the category |

Add a unique constraint on `(user_id, name)`.

### 3. `expenses`
| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Unique expense identifier |
| `amount` | `NUMERIC(12,2)` | `NOT NULL, CHECK (amount > 0)` | Expense amount (`BigDecimal` in Java) |
| `description` | `VARCHAR(255)` | `NOT NULL` | Short note about the transaction |
| `expense_date` | `DATE` | `NOT NULL` | Date the expense occurred |
| `category_id` | `BIGINT` | `NOT NULL, FOREIGN KEY -> categories(id)` | Associated category |
| `user_id` | `BIGINT` | `NOT NULL, FOREIGN KEY -> users(id)` | Owner of the expense |

Index `(user_id, expense_date)` for date-filtered lists. Reject deletion of a category while it is used by an expense or budget.

### 4. `budgets`
| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Unique budget identifier |
| `month_year` | `VARCHAR(7)` | `NOT NULL` | Target month in `YYYY-MM` format |
| `limit_amount` | `NUMERIC(12,2)` | `NOT NULL, CHECK (limit_amount > 0)` | Monthly spending cap (`BigDecimal`) |
| `category_id` | `BIGINT` | `NOT NULL, FOREIGN KEY -> categories(id)` | Target category |
| `user_id` | `BIGINT` | `NOT NULL, FOREIGN KEY -> users(id)` | Owner of the budget |

Enforce one budget per `(user_id, category_id, month_year)`. Validate `month_year` as `YYYY-MM` at the API boundary. For this single-currency project, document the assumed currency and use `BigDecimal` consistently.

### Data and Query Rules

- Store timestamps such as `created_at` in UTC. Use `LocalDate` for expense dates and a clearly defined month boundary for reports (`[first day, first day of next month)`).
- Scope reads, updates, deletes, and aggregate queries by the authenticated user in repository queries. A category referenced by an expense or budget must belong to that same user.
- Return `404` for a user-scoped resource that does not exist or belongs to another user, so IDs do not reveal another user's data.
- Inspect generated SQL for paginated lists and report queries; demonstrate and fix at least one N+1 query. Do not fetch a collection in a paginated query without checking the resulting SQL.

---

## Core API Endpoints

### Authentication (`/api/auth`)
- `POST /api/auth/register` — Register a new user account
- `POST /api/auth/login` — Authenticate credentials and receive a JWT

### Categories (`/api/categories`)
- `GET /api/categories` — List all categories belonging to the authenticated user
- `POST /api/categories` — Create a new expense category
- `DELETE /api/categories/{id}` — Delete a category

### Expenses (`/api/expenses`)
- `POST /api/expenses` — Log a new expense
- `GET /api/expenses` — List expenses with pagination and optional filters (`categoryId`, `startDate`, `endDate`)
- `GET /api/expenses/{id}` — Retrieve details of a single expense
- `PUT /api/expenses/{id}` — Update an existing expense
- `DELETE /api/expenses/{id}` — Remove an expense

### Budgets & Reporting (`/api/budgets`)
- `PUT /api/budgets/{month}/{categoryId}` — Create or replace one monthly category budget; return `201` on creation and `200` on replacement
- `GET /api/budgets/summary?month=YYYY-MM` — Compare total spending vs. budget limits per category

### API Contract to Document

- Define example request and response bodies, status codes, and `ProblemDetail` responses in OpenAPI for every endpoint.
- Use stable pagination and sorting defaults for `GET /api/expenses`; define the maximum page size and reject invalid date ranges.
- Use `400` for malformed or invalid requests, `401` for missing/invalid credentials, `403` for authenticated actions that are forbidden independently of resource ownership, `404` for missing or other-user resources, and `409` for unique constraint conflicts.
- Decide whether expense updates are full replacements (`PUT`) or partial updates (`PATCH`); document required fields accordingly.

---

## Implementation Milestones & Skills Checklist

### Foundation: Java and Spring

- [ ] Review Java records, generics, collections, exceptions, `Optional`, `Stream`, `BigDecimal`, and the `java.time` types used in this API.
- [ ] Build a tiny Spring Boot endpoint and trace how component scanning, constructor injection, configuration properties, and auto-configuration create the objects it uses.
- [ ] Explain the difference between a plain Java method call and a call intercepted by a Spring proxy, especially for `@Transactional`.

**Skills to Explain:** Why money uses `BigDecimal`, when to use `LocalDate` versus `Instant`, how a bean is created, and why self-invocation can bypass proxy-based behavior.

### Milestone 1: Project Setup, Database & Basic CRUD
**Goal:** Spin up PostgreSQL via Docker, apply Flyway migrations, and expose basic CRUD endpoints for categories and expenses.

- [ ] Generate project via Spring Initializr (`Spring Web`, `Spring Data JPA`, `PostgreSQL Driver`, `Flyway Migration`, `Validation`)
- [ ] Configure `docker-compose.yml` for local PostgreSQL instance
- [ ] Write `V1__init_schema.sql` Flyway migration with foreign keys, unique constraints, checks, and indexes; include `users` now so owner relationships can be modeled before login is implemented
- [ ] Implement `Category` and `Expense` JPA entities with `@ManyToOne` mappings and `BigDecimal` currency fields
- [ ] Create `CategoryRepository` and `ExpenseRepository` extending `JpaRepository`
- [ ] Implement service and controller layers using constructor dependency injection
- [ ] Use test fixtures or a local-only development identity until authentication is implemented; never accept an owner ID from the request body
- [ ] Start with request/response records rather than exposing entities, and add validation and HTTP tests alongside the first endpoints
- [ ] Configure Maven Surefire/Failsafe so `*Test.java` runs in `test` and `*IT.java` runs in `verify`

**Skills to Explain:** Maven lifecycle, Spring IoC and constructor injection, JPA entity states and relationships, Flyway schema versioning, and the difference between an isolated unit test and a PostgreSQL integration test.

---

### Milestone 2: DTOs, Validation, Filtering & Global Error Handling
**Goal:** Validate API contracts, add filtering and pagination, and calculate monthly spending reports.

- [ ] Complete immutable **Java Records** for request/response DTOs and keep JPA entities out of controllers
- [ ] Add Jakarta Bean Validation annotations (`@Valid`, `@NotBlank`, `@Positive`, `@PastOrPresent`)
- [ ] Implement `@RestControllerAdvice` returning RFC 7807 `ProblemDetail` JSON responses for `400` and `404` errors
- [ ] Add `Pageable` pagination and dynamic query filters (`categoryId`, `startDate`, `endDate`)
- [ ] Write custom JPQL aggregate queries (`SUM`) for monthly spending summaries
- [ ] Optimize queries using `@EntityGraph` or `JOIN FETCH` to prevent the N+1 query problem
- [ ] Add tests for invalid inputs, date boundaries, stable sorting, unique conflicts, category deletion rules, and SQL-backed report totals
- [ ] Inspect SQL and explain the transaction boundary and lazy-loading behavior for one endpoint

**Skills to Explain:** DTO mapping, Bean Validation, HTTP status codes, transaction boundaries, lazy loading, Spring Data pagination, JPQL aggregation, and why a selected query avoids N+1 loading.

---

### Milestone 3: Authentication & Multi-User Data Isolation
**Goal:** Secure all endpoints with stateless JWT authentication and ensure users can only access their own records.

- [ ] Add `spring-boot-starter-security` and JWT dependencies
- [ ] Configure `SecurityFilterChain` with stateless session management (`SessionCreationPolicy.STATELESS`)
- [ ] Hash passwords using Argon2id via `DelegatingPasswordEncoder` during registration and upgrade existing BCrypt hashes after successful login
- [ ] Use Spring Security's JWT resource-server support to validate `Authorization: Bearer <token>` headers; use a custom filter only as a separate learning exercise
- [ ] Issue short-lived signed access tokens with signing material supplied through configuration, never source control; define token expiry and invalid-token behavior
- [ ] Resolve the authenticated user in the service layer and scope repository methods by that user
- [ ] Add integration tests for `401`, cross-user `404`, category ownership on writes, and user-scoped aggregates

**Skills to Explain:** The security filter chain, password hashing, JWT signature and expiry checks, authentication versus authorization, and why ownership must be enforced on every query and mutation.

---

### Milestone 4: Automated Testing, API Docs & Production Packaging
**Goal:** Finish the test suite, document the API, and run the service as a deployable application.

- [ ] Complete unit tests for budget calculations and service rules using **JUnit Jupiter** and **Mockito**
- [ ] Complete API integration tests using `@SpringBootTest` and **Testcontainers** (real PostgreSQL container), including migration and security behavior
- [ ] Enable interactive Swagger UI documentation via `springdoc-openapi`
- [ ] Enable **Spring Boot Actuator** (`/actuator/health`) for health monitoring
- [ ] Create a multi-stage `Dockerfile` and update `docker-compose.yml` to run both the API and PostgreSQL together
- [ ] Add local/test/production configuration profiles, typed configuration properties, and environment-based secrets
- [x] Add structured logs with request correlation IDs; verify that passwords and tokens never appear in logs
- [x] Use Lombok `@Slf4j` in `RequestCorrelationFilter` to learn how Lombok supplies an SLF4J logger; keep the existing safe request completion log
- [ ] Add a CI workflow that runs `./mvnw verify` and builds the application image
- [ ] From a clean checkout, run the full stack, exercise the documented API, and record the commands and results in the README

**Skills to Explain:** Unit versus integration tests, Spring test context, Testcontainers, configuration profiles, Actuator health/readiness, logging, CI, and container startup/shutdown.

---

## Further Extensions (Optional Next Steps)

Once the core application is complete, choose one extension at a time and measure its effect:

1. **Advanced persistence:** Add optimistic locking to a concurrent update path; test the conflict. Explore projections, query plans, and transaction isolation. See the [persistence plan](persistence-plan.md).
2. **Caching:** Cache monthly budget summaries only after measuring a slow query. Include the user ID in cache keys and test invalidation when expenses or budgets change. See the [Redis caching plan](caching-plan.md).
3. **Notifications:** Define an alert rule, then publish a domain event when a budget reaches 90%. Compare an in-process event with RabbitMQ and test retries and duplicate delivery. See the [notifications plan](notifications-plan.md).
4. **Virtual threads:** Enable Java 21 virtual threads and benchmark a representative workload before and after. Record throughput, latency, and any blocking bottleneck.
5. **Operations:** Add metrics and tracing, then use a load test and an intentional failure to explain what the telemetry shows. See the [observability plan](observability-plan.md).
6. **Spring JDBC practice:** After learning JPA and SQL, use `JdbcTemplate` for a user-scoped expense query with parameterized SQL. Compare it with the existing JPA repository and test it against PostgreSQL without replacing the existing JPA implementation.
