# Optional Extension — Persistence, Concurrency, and Transaction Isolation

**Status:** Planned

**Goal:** Understand how Spring Data JPA, Hibernate, and PostgreSQL coordinate concurrent updates, and use measured query plans to improve data access.

This extension builds on the [project roadmap](expense-tracker-springboot-plan.md) and [AGENTS.md](../AGENTS.md). The concurrency concepts also support the [caching](caching-plan.md) and [notifications](notifications-plan.md) extensions.

## 1. Demonstrate a lost update

The existing `PUT /api/expenses/{id}` loads a managed `Expense`, updates its fields, and relies on Hibernate dirty checking. Without a version check, two concurrent transactions can overwrite each other's changes.

Example:

| Step | Transaction A | Transaction B |
| --- | --- | --- |
| Read | Amount 10.00 | Amount 10.00 |
| Update | Amount 15.00 | Amount 20.00 |
| Commit | Succeeds | Succeeds, overwriting A |

- [ ] Reproduce the lost-update scenario against an isolated PostgreSQL database, using two independent transactions that both load the same owned expense before either commits.
- [ ] Synchronize the test with barriers or latches to make the transaction overlap deterministic.
- [ ] Inspect the generated SQL and explain how the second update overwrites the first.

**Completion criteria:** A reproducible demonstration of the conflict, including the final database state.

## 2. Add optimistic locking

- [ ] Create a new Flyway migration to add a required `version BIGINT DEFAULT 0` column to `expenses`, preserving existing records and migration history.
- [ ] Add a JPA `@Version` field to the `Expense` entity. Hibernate will manage and increment it.
- [ ] Preserve the service layer's ownership checks and transactional boundaries.
- [ ] Flush an updated entity before mapping its response so the returned version reflects the database update and any optimistic locking conflict is detected before the response is produced.
- [ ] Map Spring's optimistic locking exception to `409 Conflict` using the existing `ProblemDetail` format. Include a clear instruction for clients to retrieve the latest record and retry intentionally.

Conceptual Hibernate SQL:

```sql
UPDATE expenses
SET amount = 15.00, version = 1
WHERE id = 42 AND version = 0;
```

The second concurrent update still expects version 0, so it affects zero rows. Hibernate raises an optimistic locking exception and Spring rolls back that transaction.

```mermaid
sequenceDiagram
    participant A as Transaction A
    participant B as Transaction B
    participant P as PostgreSQL
    A->>P: Read expense version 0
    B->>P: Read expense version 0
    A->>P: Update where version = 0
    P-->>A: Version 1, commit
    B->>P: Update where version = 0
    P-->>B: Zero rows updated
    B-->>B: Optimistic locking conflict
```

### Client-side version checks

Overlapping database transactions are only one form of a lost update. A client may also fetch an expense, let another client change it, then submit an outdated replacement.

- [ ] Add the current version to `ExpenseResponse`.
- [ ] Introduce an `ExpenseUpdateRequest` record with the existing four replacement fields and a required, nonnegative `version`.
- [ ] Check the supplied version against the owned entity in the update service and return `409` if outdated. The JPA version field also protects the subsequent database write from a transaction that races with the request.
- [ ] Update the affected API contract, Swagger examples, README, and existing update tests to include the version. This is an intentional change to the PUT request contract; create requests still use `ExpenseRequest`.

**Completion criteria:** Two clients reading version 0 cannot both overwrite each other. The successful client receives the new version, the stale client receives 409, and the winning data remains intact.

## 3. Concurrency integration tests

- [ ] Use real PostgreSQL through Testcontainers and two separate transactions, each with its own persistence context, to verify that exactly one overlapping update succeeds.
- [ ] Test successful replacement with the current version and a subsequent update with the new version.
- [ ] Test two sequential HTTP requests using the same version; the stale request returns 409 and leaves the successful update unchanged.
- [ ] Test missing/invalid version (400), missing or other-user expense (404), and missing authentication (401).
- [ ] Test concurrent deletion and update behavior and confirm unsuccessful transactions leave data consistent.
- [ ] Verify the original CRUD, report, and ownership tests still pass.
- [ ] Run `./mvnw verify`.

**Completion criteria:** Tests prove the database-level race and the HTTP-level stale client conflict independently.

## 4. Inspect SQL query plans

Use a disposable PostgreSQL database containing a representative dataset with multiple users, categories, months, and many expenses. Capture actual SQL and run `EXPLAIN (ANALYZE, BUFFERS)` for the read queries.

| Query | What to inspect |
| --- | --- |
| Expense list sorted by date and ID | Index scans, sort operation, rows and execution time |
| Expense list filtered by category and date | Selectivity and composite-index usage |
| Pagination count query | Rows scanned and actual time |
| Monthly category spending aggregate | Date range, index usage and aggregation strategy |

The existing `expenses_user_date_idx` index covers `(user_id, expense_date)`. Evaluate whether an additional index supports the current ordering or selective filters. Candidate indexes can include `(user_id, expense_date DESC, id DESC)` and `(user_id, category_id, expense_date DESC, id DESC)`.

- [ ] Record baseline execution plans and runtimes with PostgreSQL statistics updated via `ANALYZE`.
- [ ] Test candidate indexes only in the disposable database first, keeping data and query parameters fixed.
- [ ] Compare execution time, scanned rows, buffer usage, index storage and write cost.
- [ ] Add a new migration for an index only when the representative query measurements justify it.
- [ ] Confirm owner predicates and pagination behavior remain correct.

**Completion criteria:** Explain the PostgreSQL plan output and justify any index change with measured evidence.

## 5. Transaction isolation experiments

Use two PostgreSQL sessions or separate Spring transactions to demonstrate how isolation levels affect the same data.

| Isolation level | Expected experience in PostgreSQL |
| --- | --- |
| READ COMMITTED | Each statement can see committed changes from another transaction. |
| REPEATABLE READ | Reads in one transaction share a stable snapshot. Concurrent updates can fail due to serialization conflicts. |
| SERIALIZABLE | PostgreSQL can abort transactions when their combined execution cannot safely be serialized. |

- [ ] Demonstrate a non-repeatable read under READ COMMITTED using two sessions.
- [ ] Repeat the read experiment under REPEATABLE READ and observe the stable snapshot.
- [ ] Demonstrate a SERIALIZABLE conflict using a deterministic two-transaction scenario.
- [ ] Explain how optimistic locking differs from PostgreSQL isolation and from the existing pessimistic category lock used when setting a budget.
- [ ] Consider whether `BudgetService.summary` needs a stable snapshot across its multiple SQL reads. Make any isolation change narrowly scoped and justify it with an integration test.
- [ ] Document retry behavior for serialization failures and optimistic lock conflicts. Avoid automatically retrying a stale client replacement that could overwrite newer user changes.

**Completion criteria:** Explain the observed database behavior and why an application selects isolation and locking per operation.

## 6. Document and review

- [ ] Create `docs/persistence-notes.md` with before/after SQL, concurrency traces, query plans, and isolation experiment results.
- [ ] Update README, OpenAPI examples, and the project TODO.
- [ ] Run the full regression suite and report any API compatibility changes.

### Skills to explain

- Hibernate dirty checking and the optimistic locking `@Version` field.
- Lost updates, stale-client conflicts, and transaction rollbacks.
- Optimistic versus pessimistic locking.
- PostgreSQL indexes, `EXPLAIN ANALYZE`, and buffer metrics.
- READ COMMITTED, REPEATABLE READ, and SERIALIZABLE.
- How transaction consistency affects cached summaries and budget alert decisions.
