# AGENTS.md — Java & Spring Boot Coding Guidelines

This file provides instructions, architectural conventions, and verification commands for agents working on the expense tracker described in `docs/expense-tracker-springboot-plan.md`.

---

## 1. Tech Stack & Runtime Environment
- **Language:** Java 21 (LTS) — use modern idioms (`record`, pattern matching, `var` where clear, `Optional`, `Stream` API).
- **Framework:** Target Spring Boot 4.2; verify the selected release and dependency compatibility when generating the project. Use Jakarta EE `jakarta.*` APIs.
- **Database:** PostgreSQL 17 with Spring Data JPA (Hibernate) and Flyway migrations.
- **Security:** Spring Security with stateless JWT authentication.
- **Build Tool:** Maven (`./mvnw`).

---

## 2. Build, Run & Test Commands
When the Maven project exists, verify code changes with the relevant commands before finishing. For documentation-only changes, review the rendered Markdown and internal consistency instead. Configure Maven Surefire for `*Test.java` and Failsafe for `*IT.java` so `verify` actually runs integration tests.

- **Compile & check syntax:** `./mvnw test-compile`
- **Run unit tests only:** `./mvnw test`
- **Run unit and integration tests (including Testcontainers):** `./mvnw verify`
- **Run the application locally:** From the project root, ensure `.env` is configured, run `docker compose up -d postgres`, then run `./mvnw spring-boot:run` (Windows: `.\mvnw.cmd spring-boot:run`).
- **Run the full containerized stack:** `docker compose up --build -d --wait` from the project root using the same `.env`.
- **Package executable JAR:** `./mvnw clean package -DskipTests`

---

## 3. Architecture & Layering Rules
Follow strict layered separation under `src/main/java/com/example/expensetracker/`:

1. **`controller/` (`@RestController`)**
   - Keep controllers thin: handle HTTP routing, `@Valid` request validation, and `ResponseEntity` status codes only.
   - **NEVER** inject `Repository` classes directly into controllers. Always call the `Service` layer.
   - **NEVER** accept or return JPA `@Entity` objects in controller methods. Always map to/from `dto/` Java `record` types.
2. **`service/` (`@Service`)**
   - Contains all business logic, authorization/ownership checks, and transaction boundaries.
   - Annotate read-only query methods with `@Transactional(readOnly = true)` and write operations with `@Transactional`.
   - Enforce row-level ownership for `Category`, `Expense`, and `Budget`, including aggregate queries and referenced categories. Resolve the user from trusted authentication, never a client-supplied user ID.
3. **`repository/` (`@Repository` / `JpaRepository`)**
   - Use Spring Data derived queries or explicit `@Query` (JPQL) methods. Scope user-owned reads and mutations by user ID in the query.
   - Inspect SQL and prevent N+1 queries with appropriate projections, `@EntityGraph`, or fetch joins. Check pagination behavior before fetch-joining collections.
4. **`entity/` (`@Entity`)**
   - Use `BigDecimal` for all monetary/currency values (never `double` or `float`).
   - Prefer `FetchType.LAZY` on `@ManyToOne` and `@OneToMany` relationships.
   - Do not use Lombok `@Data` on JPA entities (it breaks `equals`/`hashCode` and triggers lazy-loading issues). Write explicit getters/setters or use `@Getter`/`@Setter` carefully.
5. **`dto/`**
   - Use immutable Java `record` types for all request and response payloads.
   - Place Jakarta Validation annotations (`@NotBlank`, `@NotNull`, `@Positive`, `@PastOrPresent`) directly on request record components.
6. **`exception/` (`@RestControllerAdvice`)**
   - Throw domain-specific exceptions (e.g., `ResourceNotFoundException`, `DuplicateResourceException`) from services.
   - Return RFC 7807 `ProblemDetail` responses from `@RestControllerAdvice` for application errors; let Spring Security handle authentication and authorization failures. Return `404` for missing or other-user resources, and `409` for uniqueness conflicts.

---

## 4. Dependency Injection & Configuration
- **Constructor Injection Only:** Always use constructor injection (`private final` fields). Do **NOT** use `@Autowired` field injection.
- **Type-Safe Config:** Bind custom properties using `@ConfigurationProperties` records rather than scattered `@Value` annotations.

### Default configuration workflow

- **Local profile by default:** Keep `spring.profiles.default: local` in `application.yml`. Launch the application from the project root so its relative configuration file path resolves correctly.
- **Native environment file import:** Use Spring Boot's built-in config import in `application-local.yml`:

  ```yaml
  spring:
    config:
      import: "optional:file:./.env[.properties]"
  ```

- **Editable local settings:** Treat the root `.env` as the default place for environment-specific local values (database settings, API port, JWT settings, and future configuration keys). Use unquoted `KEY=value` entries compatible with Java properties and Docker Compose. Process environment variables may override these values for a particular run.
- **New configuration:** Expose new environment-specific settings using placeholders in the applicable Spring configuration file and document them in `.env.example` and `README.md`. Keep the Docker Compose environment mapping in sync when containers require those settings.
- **Docker Compose:** Use the same root `.env` for Compose interpolation and explicitly pass required settings to services. Keep the API's internal database hostname and port appropriate for its container network. The API container uses the `production` profile. Restart the application or recreate containers after editing settings.
- **Test and production isolation:** Tests use the explicit `test` profile, Testcontainers connection details, and generated test credentials. Production uses the explicit `production` profile and injected environment configuration. Keep the local `.env` import confined to the local profile.
- **Secrets:** Keep `.env` and private environment variants excluded from Git and Docker build contexts. Provide an example file with safe defaults and empty secret placeholders. Preserve existing `.env` values during routine development, generate secure values when initializing a missing file, and avoid logging or displaying their contents. A database password change in `.env` does not rotate credentials in an existing database volume.

---

## 5. Database & Flyway Migration Rules
- `spring.jpa.hibernate.ddl-auto` must remain `validate` (never `update` or `create-drop` in production configs).
- Enforce required foreign keys, unique `(user_id, name)` categories, unique `(user_id, category_id, month_year)` budgets, positive monetary values, and indexes for user/date expense queries in migrations.
- Define category deletion behavior explicitly; reject deletion while related expenses or budgets exist unless a later migration and API change specifies another rule.
- Every schema change requires a new versioned SQL file in `src/main/resources/db/migration/` following the naming convention:
  `V{version}__{short_description}.sql` (e.g., `V2__add_budget_table.sql`).
- **Never** edit an existing Flyway migration file that has already been committed/applied.

---

## 6. Testing Standards
- **Unit Tests (`*Test.java`):** Test service logic in isolation using **JUnit Jupiter** (the version managed by Spring Boot) and **Mockito** (`@ExtendWith(MockitoExtension.class)`). Do not load the Spring context for unit tests.
- **Integration Tests (`*IT.java`):** Test full API flows, security rules, and SQL queries using `@SpringBootTest` + `MockMvc`/`RestTestClient` backed by **Testcontainers** (`@ServiceConnection` with `PostgreSQLContainer`).
- Add tests as endpoints and rules are built, including success, `400`, `401`, cross-user `404`, and `409` cases where applicable. Verify report totals and month boundaries against PostgreSQL.

---

## 7. Security Checklist
- Hash new passwords with Argon2id through Spring Security's `DelegatingPasswordEncoder` (16-byte salt, 32-byte hash, 19 MiB memory, two iterations, parallelism one). Recognize historical BCrypt hashes, including unprefixed ones, and upgrade them after a successful login via `UserDetailsPasswordService`. Retain the 72-byte verification limit for legacy BCrypt only.
- Never log passwords, raw JWT tokens, or sensitive user PII.
- Keep session management stateless (`SessionCreationPolicy.STATELESS`).
- Prefer Spring Security's JWT resource-server support for token validation. Keep signing material out of source control and verify token signatures and expiration.
- Keep Swagger UI and OpenAPI enabled only in intended development/test environments. Expose minimal health status in production, and keep request correlation logs free of raw credentials and request body data.
