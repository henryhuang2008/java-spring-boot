# Stage 2 — API contracts, queries, and budgets

## Verification

The Maven Wrapper `verify` build passed with one unit test and seven PostgreSQL integration tests. The test suite exercised pagination and combined filters, an independent owner, invalid request bodies and parameters, budget creation and replacement, category deletion conflicts, December/January report boundaries, zero spending, and categories without budgets.

With `SPRING_JPA_SHOW_SQL=true`, Hibernate generated a joined expense/category query with `offset ? rows fetch first ? rows only` and a separate count query when necessary. The budget summary generated `SUM(amount)` grouped by category and two additional category/budget queries, plus the owner lookup. The N+1 demonstration in `QueryBudgetIT.fetchingCategoriesTogetherEliminatesNPlusOneQueries` counted four SQL statements when accessing three lazy categories and one statement with an entity graph. The database performed pagination directly.

The tests ran against PostgreSQL 17.12 with the same temporary Maven proxy settings and Testcontainers Ryuk workaround used during Stage 1. These settings apply only to the local verification process.

## 1. Consistent HTTP errors

`ApiExceptionHandler` extends Spring MVC's `ResponseEntityExceptionHandler`. This allows framework errors, including malformed JSON, invalid path or query parameters, and body validation errors, to use Problem Details. Service exceptions map to clear HTTP status codes.

| Status | Meaning | Example |
| --- | --- | --- |
| 400 | Invalid request | Negative amount, invalid month, reversed date range |
| 404 | The requested owned resource cannot be found | Another user's category ID |
| 409 | The operation conflicts with existing data | Duplicate category name, deletion of a category in use |

### 400 Bad Request — Invalid input

The client sends data that violates the API contract. For example, a request to create an expense contains a negative amount.

```json
{
  "amount": -50,
  "description": "Lunch",
  "expenseDate": "2026-12-22",
  "categoryId": 1
}
```

The `@Positive` constraint on `ExpenseRequest.amount` causes Jakarta Validation to reject the request with `400 Bad Request` before the controller method executes. The service also throws `InvalidRequestException` for invalid filters such as a reversed date range.

### 404 Not Found — Resource unavailable

```http
GET /api/expenses/999
```

The repository searches for an expense using both its ID and the current user's ID. If no matching row exists, the service throws `ResourceNotFoundException`, which the exception handler maps to `404 Not Found`. This also prevents clients from discovering whether a particular resource ID belongs to another user.

### 409 Conflict — Conflict with existing data

```http
DELETE /api/categories/1
```

This request conflicts with the current database state when an expense or budget is linked to category 1. PostgreSQL rejects the deletion because of its foreign key constraint. The exception handler converts the resulting `DataIntegrityViolationException` to `409 Conflict`. Creating a category with a name that already belongs to the user also returns `409`.

### Problem Details

Spring returns a consistent JSON error format using `ProblemDetail`. For the negative amount example, the response resembles:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Request validation failed.",
  "instance": "/api/expenses",
  "errors": [
    {
      "field": "amount",
      "message": "must be greater than 0"
    }
  ]
}
```

Validation errors contain field names and messages without echoing rejected values. Message text may vary by locale. The `errors` field is our extension for body validation errors.

### Why DTOs keep the HTTP contract separate from JPA entities

A DTO (Data Transfer Object) defines the data exchanged with API clients. A JPA entity represents persistent data managed by Hibernate.

| | DTO | JPA entity |
| --- | --- | --- |
| Example | `ExpenseRequest`, `ExpenseResponse` | `Expense` |
| Purpose | API contract | Database mapping |
| Annotations | `@NotNull`, `@Positive` | `@Entity`, `@Column`, `@ManyToOne` |
| Lifecycle | Ordinary Java object | Can be managed by a persistence context |

Our request record accepts the fields the client is allowed to provide.

```java
public record ExpenseRequest(
    @NotNull @Positive @Digits(integer = 10, fraction = 2)
    BigDecimal amount,
    @NotBlank @Size(max = 255) String description,
    @NotNull @PastOrPresent LocalDate expenseDate,
    @NotNull @Positive Long categoryId
) {}
```

The entity includes the generated ID, category and owner relationships, and mapping annotations. Here are its fields with some persistence annotations omitted for readability.

```java
@Entity
@Table(name = "expenses")
public class Expense {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private BigDecimal amount;
    private String description;
    private LocalDate expenseDate;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Category category;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User user;
}
```

The service maps between the client-facing DTOs and the persistent entity.

```mermaid
flowchart LR
    A["Request JSON"] --> B["ExpenseRequest DTO"]
    B --> C["ExpenseService"]
    C --> D["Expense entity"]
    D <--> E[(PostgreSQL)]
    D --> F["ExpenseResponse DTO"]
    F --> G["Response JSON"]
```

- **Security.** The service chooses the current owner. The request DTO does not expose a field to assign ownership.
- **Flexibility.** The database schema can evolve independently of the JSON contract when the mapping is adjusted accordingly.
- **Validation.** Each endpoint can define the required fields and their constraints. For example, both expense creation and full replacement require all four request fields.
- **Performance.** Explicit DTO mapping prevents automatic serialization of entity relationships and lets the service decide which associated data it needs.

The DTO defines the API contract, while the JPA entity defines the persistence mapping.

Read [ApiExceptionHandler.java](../src/main/java/com/example/expensetracker/exception/ApiExceptionHandler.java), [ExpenseRequest.java](../src/main/java/com/example/expensetracker/dto/ExpenseRequest.java), [ExpenseResponse.java](../src/main/java/com/example/expensetracker/dto/ExpenseResponse.java), and [Expense.java](../src/main/java/com/example/expensetracker/entity/Expense.java).

## 2. Pagination and dynamic filtering

The expense list now returns a stable page DTO instead of an array. Its default ordering is `expenseDate DESC, id DESC`, using the unique ID to break ties. All pages use the same order, and the maximum size is 100. Insertions and deletions between requests can still shift offset-based pages.

The request path is:

```mermaid
flowchart TD
    A["GET /api/expenses?page=0&size=20"] --> B["ExpenseController binds query parameters"]
    B --> C["ExpenseFilter"]
    C --> D["ExpenseService validates filters and resolves owner"]
    D --> E["Specification + PageRequest"]
    E --> F["ExpenseRepository"]
    F --> G["PostgreSQL"]
    G --> H["Page of Expense entities"]
    H --> I["PageResponse of ExpenseResponse DTOs"]
```

A Spring Data `Specification` builds a SQL predicate for every provided filter. Every query includes `user_id = currentUser.id`. A category filter is also checked against the authenticated owner (the local development owner until Stage 3).

Conceptual SQL for a filtered page:

```sql
SELECT e.*
FROM expenses e
WHERE e.user_id = 1
  AND e.category_id = 2
  AND e.expense_date >= '2026-12-01'
  AND e.expense_date <= '2026-12-31'
ORDER BY e.expense_date DESC, e.id DESC
LIMIT 20 OFFSET 0;
```

Spring Data may also execute a count query to calculate the total pages. The repository uses an entity graph for the to-one category association, which can be fetched without multiplying the number of expense rows. The explicit `PageResponse` record gives the client a stable JSON contract.

Read [ExpenseService.java](../src/main/java/com/example/expensetracker/service/ExpenseService.java), [ExpenseRepository.java](../src/main/java/com/example/expensetracker/repository/ExpenseRepository.java), and [PageResponse.java](../src/main/java/com/example/expensetracker/dto/PageResponse.java).

## 3. Idempotent budget PUT

`PUT /api/budgets/2026-12/1` sets a monthly limit for one owned category using `{"limitAmount":100.00}`. The service validates the month, locks the owned category row, then checks for a budget with the same owner, category, and month. It creates a new row or replaces the existing limit using dirty checking. The lock serializes concurrent writes for this category, while the database's unique constraint guarantees one row per owner/category/month.

Repeating the same request leaves the budget in the same state. The initial response is `201 Created`, while replacement is `200 OK` with the same budget ID.

Read [BudgetService.java](../src/main/java/com/example/expensetracker/service/BudgetService.java), [BudgetRepository.java](../src/main/java/com/example/expensetracker/repository/BudgetRepository.java), and [Budget.java](../src/main/java/com/example/expensetracker/entity/Budget.java).

## 4. Monthly spending summary

`GET /api/budgets/summary?month=2026-12` calculates spending for each owned category. `YearMonth` provides the first day of the selected month and the first day of the following one.

```sql
SELECT category_id, SUM(amount)
FROM expenses
WHERE user_id = 1
  AND expense_date >= '2026-12-01'
  AND expense_date < '2027-01-01'
GROUP BY category_id;
```

The expense query returns aggregate projections with category IDs and totals. The service combines them with all owned categories and their monthly limits from two additional list queries. This avoids repeated queries per category. A category without an expense has spent amount zero. A category without a budget has null limit and remaining amount. Overspending produces a negative remaining amount.

The report uses PostgreSQL's default read-committed transaction isolation. Concurrent writes can occur between its separate queries. A consistent snapshot across multiple report queries is a useful exercise when studying transaction isolation.

## Review exercises

- Follow a filtered GET from controller binding through specifications and the SQL count query. Explain why sorting by date alone could repeat or skip tied results across pages.
- Compare a normal expense entity query with the aggregate projection. Explain why the summary transfers fewer rows than loading every expense.
- Explain the difference between a category row lock, the unique budget constraint, and a transaction boundary.
- Explain why the monthly report uses an exclusive next-month boundary and what happens at December/January.
- Try malformed JSON and invalid filters. Identify the handler returning the Problem Detail body.
