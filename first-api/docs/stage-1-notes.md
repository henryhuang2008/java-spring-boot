# Stage 1 — Code reading guide

## Verification

The Maven Wrapper `verify` build succeeded on Java 21 with one service unit test and two PostgreSQL integration tests. Flyway applied V1 to PostgreSQL 17.12, and Hibernate validated the entity mappings. Docker Compose also passed configuration validation. The integration tests exercised the HTTP CRUD lifecycle, invalid input, conflicts, missing resources, and cross-user category access. The first run failed to pull the Testcontainers Ryuk image from Docker Hub. For the successful local run, `TESTCONTAINERS_RYUK_DISABLED=true` was set only in the test process, and Docker confirmed the test container was removed. Maven used a temporary proxy configuration with the official `repo1.maven.org` mirror. These environment workarounds are separate from project configuration.

## Trace a request — Create an expense

Follow `POST /api/expenses` through the application. This endpoint illustrates the responsibilities of each Spring Boot layer.

```mermaid
flowchart TD
    A["HTTP POST /api/expenses"] --> B["JSON deserialization"]
    B --> C["Jakarta Validation"]
    C --> D["ExpenseController"]
    D --> E["ExpenseService — Transaction begins"]
    E --> F["CategoryRepository / ExpenseRepository"]
    F --> G["Hibernate generates SQL"]
    G --> H[(PostgreSQL)]
    H --> I["Expense entity"]
    I --> J["ExpenseResponse DTO"]
    J --> K["Transaction commits"]
    K --> L["HTTP 201 Created"]
```

### 1. HTTP input

The client sends a request with a JSON body.

```http
POST /api/expenses
Content-Type: application/json
```

```json
{
  "amount": 12.40,
  "description": "Lunch",
  "expenseDate": "2026-12-22",
  "categoryId": 1
}
```

Spring MVC receives the request and uses Jackson to deserialize the JSON into an `ExpenseRequest` object. The example assumes that category 1 exists and belongs to the current user.

### 2. Validation

The request DTO defines the accepted fields and their constraints.

```java
public record ExpenseRequest(
    @NotNull @Positive @Digits(integer = 10, fraction = 2)
    BigDecimal amount,

    @NotBlank @Size(max = 255)
    String description,

    @NotNull @PastOrPresent
    LocalDate expenseDate,

    @NotNull @Positive
    Long categoryId
) {}
```

An amount of `-12.40`, a blank description, or a future expense date results in `400 Bad Request` before the controller method is executed.

Read [ExpenseRequest.java](../src/main/java/com/example/expensetracker/dto/ExpenseRequest.java).

### 3. Controller

```java
@PostMapping
public ResponseEntity<ExpenseResponse> create(
        @Valid @RequestBody ExpenseRequest request) {
    var expense = service.create(request);
    return ResponseEntity
        .created(URI.create("/api/expenses/" + expense.id()))
        .body(expense);
}
```

- `@PostMapping` routes the HTTP POST request to this method.
- `@RequestBody` binds the incoming JSON to the DTO.
- `@Valid` triggers Jakarta Validation.
- `service.create(request)` delegates work to the service injected by Spring.

Read [ExpenseController.java](../src/main/java/com/example/expensetracker/controller/ExpenseController.java).

### 4. Service

```java
@Transactional
public ExpenseResponse create(ExpenseRequest request) {
    User user = currentUser.get();
    Category category = findCategory(
        request.categoryId(), user.getId());

    return toResponse(expenses.save(new Expense(
        request.amount(),
        request.description(),
        request.expenseDate(),
        category,
        user
    )));
}
```

The service resolves the current user, checks category ownership, creates an entity, saves it, and maps it to a response DTO. Spring's transaction proxy begins a transaction before invoking the service method. A category owned by a different user produces `404 Not Found`.

Read [ExpenseService.java](../src/main/java/com/example/expensetracker/service/ExpenseService.java).

### 5. Repository

```java
public interface ExpenseRepository extends JpaRepository<Expense, Long> {
    // Additional methods omitted for this example.
}
```

Spring Data JPA automatically provides inherited methods such as `save()`, `findById()`, and `delete()`, along with implementations for derived repository queries. It creates a repository proxy at runtime.

Read [ExpenseRepository.java](../src/main/java/com/example/expensetracker/repository/ExpenseRepository.java) and [CategoryRepository.java](../src/main/java/com/example/expensetracker/repository/CategoryRepository.java).

### 6. SQL and PostgreSQL

Hibernate translates repository operations into SQL. The following equivalent SQL illustrates the operations for a development user with ID 1. Hibernate's actual SQL uses bound parameters and may use aliases or a different column order.

```sql
-- Resolve current development user
SELECT * FROM users
WHERE email = 'local-dev@example.invalid';

-- Verify category ownership
SELECT * FROM categories
WHERE id = 1 AND user_id = 1;

-- Insert expense
INSERT INTO expenses (
    amount, description, expense_date, category_id, user_id
)
VALUES (
    12.40, 'Lunch', '2026-12-22', 1, 1
);
```

PostgreSQL generates the expense ID and validates its amount and foreign keys. The composite foreign key also ensures that the category belongs to the expense owner. If an unchecked exception occurs inside the transaction, Spring rolls back by default.

Read [Expense.java](../src/main/java/com/example/expensetracker/entity/Expense.java) and [V1__init_schema.sql](../src/main/resources/db/migration/V1__init_schema.sql).

### 7. Response mapping

The service maps the saved entity to an `ExpenseResponse` record. After the service returns, Spring commits the transaction. The controller creates the response and Jackson serializes the DTO to JSON.

```http
HTTP/1.1 201 Created
Location: /api/expenses/42
Content-Type: application/json
```

```json
{
  "id": 42,
  "amount": 12.40,
  "description": "Lunch",
  "expenseDate": "2026-12-22",
  "categoryId": 1
}
```

The ID of 42 is illustrative. PostgreSQL assigns the actual ID when a new expense is saved.

Read [ExpenseResponse.java](../src/main/java/com/example/expensetracker/dto/ExpenseResponse.java).

### Responsibilities at a glance

| Component | Responsibility |
| --- | --- |
| DTO | API data contract and input validation |
| Controller | HTTP routing, status codes, and responses |
| Service | Business logic, ownership checks, and transaction boundaries |
| Repository | Data access |
| Entity | Mapping Java objects to database tables |
| Hibernate | Translating persistence operations into SQL |
| PostgreSQL | Storing data and enforcing database constraints |

## JPA entity states

The persistence context is the collection of entity instances that Hibernate currently manages. An entity's state describes its relationship to that context.

| State | Meaning | Expense tracker example |
| --- | --- | --- |
| Transient (new) | A Java object that has not been associated with a persistence context. | `new Expense(...)` before saving |
| Managed | Hibernate tracks changes to the entity in the persistence context. | An expense returned by a repository inside a transaction |
| Detached | The entity still exists as a Java object, but its persistence context has closed or released it. | An expense instance used after the service transaction ends |
| Removed | Hibernate has marked a managed entity for deletion. | `expenses.delete(expense)` within a transaction |

```mermaid
flowchart LR
    A["Transient"] -->|"persist / save new entity"| B["Managed"]
    B -->|"context closes / detach"| C["Detached"]
    C -->|"merge (returns managed instance)"| B
    B -->|"remove / delete"| D["Removed"]
    D -->|"flush and commit"| E["Row deleted"]
```

### Dirty checking

Our update endpoint demonstrates a useful consequence of managed entities.

```java
@Transactional
public ExpenseResponse update(Long id, ExpenseRequest request) {
    Long userId = currentUser.get().getId();
    Expense expense = findExpense(id, userId);
    Category category = findCategory(request.categoryId(), userId);

    expense.update(request.amount(), request.description(),
                   request.expenseDate(), category);

    return toResponse(expense);
}
```

Hibernate loads the expense into the persistence context. The call to `expense.update(...)` changes its fields while it is managed. Hibernate detects those changes through **dirty checking** and executes an SQL `UPDATE` when flushing the persistence context, typically before the transaction commits. That is why this method works without an explicit `expenses.save(expense)` call.

Changing that same expense after it becomes detached would not automatically update PostgreSQL. A subsequent transaction can merge detached data or load the managed entity again and apply the requested changes, as our service does.

Read [ExpenseService.java](../src/main/java/com/example/expensetracker/service/ExpenseService.java) and [Expense.java](../src/main/java/com/example/expensetracker/entity/Expense.java).

## Lazy loading

An expense belongs to a category and a user. The entity declares both relationships as lazy.

```java
@ManyToOne(fetch = FetchType.LAZY, optional = false)
@JoinColumn(name = "category_id")
private Category category;
```

Lazy loading allows Hibernate to defer fetching the related category until the application needs its data. For example, when a query loads an expense with category ID 7, Hibernate may hold a proxy for that category and fetch its row when the application reads `expense.getCategory().getName()`. Accessing just the identifier can often be satisfied without loading the whole category.

### The N+1 query problem

Suppose a list query loads 100 expenses, each with a different category. With lazy loading, accessing every category name could execute one query for the expenses and up to 100 additional queries for their categories. That is the N+1 query problem.

Our repository explicitly fetches the category when listing or retrieving expenses.

```java
@EntityGraph(attributePaths = "category")
List<Expense> findAllByUserIdOrderById(Long userId);
```

The entity graph tells Hibernate to load the category together with the requested expenses. For this to-one association, Hibernate can use a fetch join to avoid issuing a separate category query for every expense. Inspect the generated SQL to confirm this behavior in practice. The current response includes only the category ID, so reading a category name is an illustrative extension.

### LazyInitializationException

We disable Open Session in View in `application.yml`.

```yaml
spring:
  jpa:
    open-in-view: false
```

After a normal service transaction finishes, the persistence context closes. If an unfetched lazy association is then accessed, Hibernate can throw a `LazyInitializationException`. Our services map managed entities into DTOs inside the transaction, so the controller receives the response data it needs.

Read [ExpenseRepository.java](../src/main/java/com/example/expensetracker/repository/ExpenseRepository.java) and [application.yml](../src/main/resources/application.yml).

## Transaction boundaries

A transaction defines an atomic unit of database work. In our project, the service layer defines that unit.

```java
@Transactional
public ExpenseResponse create(ExpenseRequest request) {
    // Resolve user, check the category, and save the expense.
}

@Transactional(readOnly = true)
public ExpenseResponse get(Long id) {
    return toResponse(findExpense(id, currentUser.get().getId()));
}
```

When the controller invokes the transactional service through its Spring proxy, the normal sequence is:

```mermaid
sequenceDiagram
    participant C as Controller
    participant P as Spring transaction proxy
    participant S as ExpenseService
    participant DB as PostgreSQL
    C->>P: create(request)
    P->>DB: Begin transaction
    P->>S: Invoke service method
    S->>DB: Read owner and category, insert expense
    alt Success
        S-->>P: ExpenseResponse
        P->>DB: Commit
        P-->>C: ExpenseResponse
    else Exception requiring rollback
        S-->>P: Exception
        P->>DB: Rollback
        P-->>C: Propagate exception
    end
```

The transaction starts before the method executes and commits before the successful response reaches the controller. If a runtime exception escapes the method, Spring rolls back by default. Checked exceptions require an explicit rollback rule if they should trigger rollback.

For example, if a write inserts an expense and a second database operation fails within the same transaction, the insert can be rolled back with the other operation.

The `readOnly = true` setting gives Spring and Hibernate a hint to optimize reads; it does not guarantee that every possible write is prohibited. Placing transaction boundaries around service methods lets authorization checks, repository calls, and DTO conversion share the same persistence context.

Direct calls between methods on the same object can bypass the Spring proxy. A separate transactional annotation on a self-invoked method will not take effect through that proxy.

## Flyway vs. Hibernate schema generation

Flyway and Hibernate both interact with database schemas, but they have different responsibilities.

| | Flyway | Hibernate |
| --- | --- | --- |
| Primary purpose | Version and apply database migrations | Map Java entities to database tables |
| Schema source | Explicit SQL migration files | Entity metadata and mapping annotations |
| Schema history | Records applied versions and checksums | Does not maintain a migration history |
| Project configuration | Applies files under `db/migration` | Uses `ddl-auto: validate` to check mappings |

### Flyway owns the schema changes

Our initial migration creates the four tables, indexes, and constraints using SQL.

```text
src/main/resources/db/migration/
    V1__init_schema.sql
```

If we later need a new column, such as a note on budgets, we create the next unused migration version.

```sql
-- Example: V2__add_budget_note.sql
ALTER TABLE budgets ADD COLUMN note VARCHAR(255);
```

On startup, Flyway checks its `flyway_schema_history` table and applies pending migrations in version order. Existing applied migrations stay unchanged so every database can follow the same migration history.

### Hibernate maps and validates the schema

Hibernate can generate a schema from JPA mappings when configured with one of the schema generation modes.

| `ddl-auto` value | Behavior |
| --- | --- |
| `none` | No schema action |
| `validate` | Checks mapping compatibility with the existing schema |
| `update` | Attempts to modify the schema based on mappings |
| `create` | Creates the schema, replacing existing mapped objects as needed |
| `create-drop` | Creates the schema and drops it when the session factory closes |

Our application uses:

```yaml
spring:
  jpa:
    hibernate:
      ddl-auto: validate
```

Flyway applies migrations first. Hibernate then validates the existing schema against the entity mappings. If a mapped column or table is missing, startup can fail so the mismatch is discovered early. Hibernate validation does not check every database constraint or index, so migrations and integration tests remain important.

Read [V1__init_schema.sql](../src/main/resources/db/migration/V1__init_schema.sql) and [application.yml](../src/main/resources/application.yml).

## Hands-on SQL inspection

Set the environment variable below before starting the local application to see the SQL Hibernate executes.

```powershell
$env:SPRING_JPA_SHOW_SQL = 'true'
```

Create an expense, update its amount, and list expenses. Identify the insert, the update generated by dirty checking, and the SQL used to load the expense and category. Compare the actual queries with the examples above.

## Practice questions

- Why does the schema also enforce the `(category_id, user_id)` foreign key?
- Which class knows the HTTP status codes? Which class owns the business rules?
- Why is `@Transactional` on the service? What would happen if a service called its own transactional method directly?
- Why does category deletion fail if an expense references it?
- How would you prove that only the current user's expenses appear in a list?

The local identity is a replaceable interface. Stage 3 will resolve the user from a validated JWT. For development, the application binds to loopback and requires the `local` profile to create the identity provider.
