# AGENTS.md — Java & Spring Boot Coding Guidelines

This file provides instructions, architectural conventions, and verification commands for AI coding agents working in this Java 21 / Spring Boot 4.2 repository.

---

## 1. Tech Stack & Runtime Environment
- **Language:** Java 21 (LTS) — use modern idioms (`record`, pattern matching, `var` where clear, `Optional`, `Stream` API).
- **Framework:** Spring Boot 4.2 (Jakarta EE namespace `jakarta.*`, never `javax.*`).
- **Database:** PostgreSQL 17 with Spring Data JPA (Hibernate) and Flyway migrations.
- **Security:** Spring Security with stateless JWT authentication.
- **Build Tool:** Maven (`./mvnw`).

---

## 2. Build, Run & Test Commands
Always verify changes by compiling and running tests before finishing a task:

- **Compile & check syntax:** `./mvnw test-compile`
- **Run unit tests only:** `./mvnw test`
- **Run all tests (including Testcontainers integration tests):** `./mvnw verify`
- **Run the application locally:** `./mvnw spring-boot:run`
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
   - Enforce row-level ownership: every query/mutation on user-scoped resources (`Category`, `Expense`, `Budget`) must verify ownership against the authenticated user.
3. **`repository/` (`@Repository` / `JpaRepository`)**
   - Use Spring Data derived queries or explicit `@Query` (JPQL) methods.
   - Prevent N+1 query issues using `@EntityGraph` or `JOIN FETCH` when loading associations.
4. **`entity/` (`@Entity`)**
   - Use `BigDecimal` for all monetary/currency values (never `double` or `float`).
   - Prefer `FetchType.LAZY` on `@ManyToOne` and `@OneToMany` relationships.
   - Do not use Lombok `@Data` on JPA entities (it breaks `equals`/`hashCode` and triggers lazy-loading issues). Write explicit getters/setters or use `@Getter`/`@Setter` carefully.
5. **`dto/`**
   - Use immutable Java `record` types for all request and response payloads.
   - Place Jakarta Validation annotations (`@NotBlank`, `@NotNull`, `@Positive`, `@PastOrPresent`) directly on request record components.
6. **`exception/` (`@RestControllerAdvice`)**
   - Throw domain-specific exceptions (e.g., `ResourceNotFoundException`, `AccessDeniedException`, `DuplicateResourceException`) from services.
   - Handle all exceptions centrally in a `@RestControllerAdvice` class returning RFC 7807 `ProblemDetail` responses.

---

## 4. Dependency Injection & Configuration
- **Constructor Injection Only:** Always use constructor injection (`private final` fields). Do **NOT** use `@Autowired` field injection.
- **Type-Safe Config:** Bind custom properties using `@ConfigurationProperties` records rather than scattered `@Value` annotations.
- **Secrets:** Never hardcode database passwords, API keys, or JWT signing secrets in `application.yml` or source files. Reference environment variables (e.g., `${JWT_SECRET}`).

---

## 5. Database & Flyway Migration Rules
- `spring.jpa.hibernate.ddl-auto` must remain `validate` (never `update` or `create-drop` in production configs).
- Every schema change requires a new versioned SQL file in `src/main/resources/db/migration/` following the naming convention:
  `V{version}__{short_description}.sql` (e.g., `V2__add_budget_table.sql`).
- **Never** edit an existing Flyway migration file that has already been committed/applied.

---

## 6. Testing Standards
- **Unit Tests (`*Test.java`):** Test service logic in isolation using **JUnit 5** and **Mockito** (`@ExtendWith(MockitoExtension.class)`). Do not load the Spring context for unit tests.
- **Integration Tests (`*IT.java`):** Test full API flows, security rules, and SQL queries using `@SpringBootTest` + `MockMvc`/`RestTestClient` backed by **Testcontainers** (`@ServiceConnection` with `PostgreSQLContainer`).
- Every new endpoint or business rule must include tests covering both the happy path and error/unauthorized cases (`400`, `401`/`403`, `404`).

---

## 7. Security Checklist
- Hash all passwords with `BCryptPasswordEncoder`.
- Never log passwords, raw JWT tokens, or sensitive user PII.
- Keep session management stateless (`SessionCreationPolicy.STATELESS`).
