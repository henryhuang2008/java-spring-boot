# Next Extension 2 — Budget Alerts and Reliable Notifications

**Status:** Implemented with local and RabbitMQ delivery. The full test suite passed. The remaining items are the process-interruption demonstration, forced consumer database failure, a delivery-latency comparison, and a full Compose stack exercise.

**Goal:** Learn Spring's in-process events, RabbitMQ messaging, and reliable event delivery by notifying users when their spending reaches 90% of a monthly category budget.

Start after completing the [caching extension](caching-plan.md). Follow the [project roadmap](expense-tracker-springboot-plan.md) and [AGENTS.md](../AGENTS.md).

## 1. Define the domain rule

Calculate monthly category spending using the same date range as the budget report: the first day of the month inclusive through the first day of the next month exclusive.

```text
alert qualifies when spentAmount × 100 >= limitAmount × 90
```

Use `BigDecimal` multiplication and comparison to avoid floating-point rounding and division.

| Budget limit | Spending | Outcome |
| ---: | ---: | --- |
| 100.00 | 89.99 | No alert |
| 100.00 | 90.00 | Create alert |
| 100.00 | 95.00 | Alert remains unique |
| No budget | Any amount | No alert |

There is one 90% alert per user, category, and month. An alert remains a historical record even if spending later decreases. Creating or lowering a budget can trigger an alert when existing spending meets the new threshold.

- [x] Add a pure Java budget-alert policy and test the exact threshold, below/above threshold, missing budget, and decimal amounts.
- [x] Identify affected months/categories on expense creation, replacement, deletion, and budget replacement. Category or month moves consider the old and new values where relevant.
- [x] Evaluate spending against the authoritative PostgreSQL data within the write transaction. Do not consume a cached monthly summary for alert decisions.
- [x] Serialize relevant concurrent mutations for the owner in a consistent lock order, and test two concurrent expenses that together cross 90%.

**Completion criteria:** The rule is deterministic, user-scoped, and correct for simultaneous writes, month boundaries, and budget changes.

## 2. In-process Spring events

- [x] Define an immutable budget alert event with a unique event ID, owner ID, category ID, month, spending/limit snapshots, and timestamp.
- [x] Publish the event with `ApplicationEventPublisher` when the threshold qualifies.
- [x] Use `@TransactionalEventListener(phase = AFTER_COMMIT)` to start notification delivery only after the originating transaction succeeds. Use a separate write transaction for notification persistence.
- [x] Store notifications in PostgreSQL, adding a new Flyway migration with owner constraints, an event ID uniqueness constraint, and a rule preventing duplicate 90% alerts for the same owner/category/month.
- [x] Retain enough category and financial snapshot data to display historical notifications without loading live entities. Preserve the existing category deletion rules.
- [ ] Demonstrate why an in-process event alone can be lost if the application stops after committing the originating write but before delivery. The failure window is explained in [notifications notes](notifications-notes.md).

```mermaid
flowchart LR
    A[Expense or budget transaction] --> B[Evaluate alert rule]
    B --> C[Publish domain event]
    C --> D{Transaction committed?}
    D -->|Yes| E[AFTER_COMMIT listener]
    E --> F[Persist notification]
    D -->|No| G[No notification]
```

**Completion criteria:** An actual qualifying write produces a single notification locally. Rolled-back writes produce none, and duplicate events do not create duplicate notifications.

## 3. Add RabbitMQ and an outbox

Add RabbitMQ as an optional service in Docker Compose using a compatible Spring AMQP starter and RabbitMQ image. Document host, port, credentials, queue, retry, and transport-selection settings in `.env.example` and README.

- [x] Define a queue topology for budget-alert events, including a durable exchange, queue, and dead letter queue.
- [x] Add a versioned Flyway migration for an outbox table. Persist the alert event and any affected data in the same transaction. Enforce a unique owner/category/month occurrence so concurrent qualifying writes cannot enqueue multiple alerts.
- [x] Add an outbox publisher with bounded polling, safe multi-instance claims, publisher confirmation, and retry backoff.
- [x] Mark messages published only after broker confirmation. A temporary broker outage leaves committed alerts pending for retry.
- [x] Implement a RabbitMQ consumer that creates the notification transactionally using the event ID and rule uniqueness constraints, then acknowledges the message after successful persistence.

```mermaid
flowchart LR
    A[Expense or budget write] --> B["PostgreSQL transaction"]
    B --> C[Outbox event row]
    C --> D[Outbox publisher]
    D --> E[RabbitMQ queue]
    E --> F[Notification consumer]
    F --> G[Idempotent database insert]
    F -->|Repeated failure| H[Dead letter queue]
```

**Completion criteria:** An expense transaction can commit even when RabbitMQ is temporarily unavailable, and its alert remains recoverable. A broker retry or repeated event produces only one stored notification.

## 4. Retry and duplicate delivery

- [x] Distinguish publisher retry (outbox to broker) from consumer retry (broker to notification persistence).
- [x] Configure bounded consumer retry and a dead letter queue for events that continue to fail. Avoid endless immediate requeueing.
- [x] Test publisher failure before confirmation, retry after broker recovery, and simulated republishing after confirmation but before marking the outbox row.
- [ ] Test consumer failure before commit, redelivery, and duplicate delivery after a successful commit. Duplicate delivery and dead letter routing are tested, while forced database failure remains.
- [x] Verify that deduplication is enforced by database constraints as well as application logic.
- [x] Record event IDs in retry logs without exposing JWTs, passwords, or sensitive financial payloads.

## 5. Owner-scoped notification API

| Method | Endpoint | Behavior |
| --- | --- | --- |
| GET | `/api/notifications` | Return the authenticated user's notifications in a paginated, stable order |
| PATCH | `/api/notifications/{id}/read` | Mark an owned notification as read; repeated requests are idempotent |

- [x] Add notification repositories using `JdbcClient`, transactional services, and record DTOs. All reads and updates include the authenticated user's ID.
- [x] Return 404 for nonexistent or other-user notification IDs, 401 for missing/invalid authentication, and 204 for successful mark-as-read requests.
- [x] Document the API in OpenAPI so alerts can be inspected through Swagger UI locally.

The notifications are stored and viewed inside the expense tracker. External email, SMS, or push delivery can be designed separately if needed.

## 6. Integration and comparison

- [x] Use PostgreSQL and RabbitMQ Testcontainers and real authenticated HTTP requests.
- [x] Test 89.99%, exactly 90%, overspending, no budget, budget reduction, expense updates across months, and two concurrent expenses that together cross the threshold.
- [x] Verify committed writes create notifications and failed writes or rollbacks do not.
- [ ] Verify two accounts with identically named categories receive only their own alerts. The current API test confirms ownership and cross-user 404.
- [x] Test broker outage/recovery, consumer retry, dead letter routing, and duplicate message delivery.
- [ ] Compare the in-process and broker implementations under normal operation and deliberate failure. The [notes](notifications-notes.md) compare behavior, but delivery latency has not been benchmarked.
- [ ] Run Maven `verify`, exercise the real Docker Compose stack, update README and `todo.md`, and create `docs/notifications-notes.md`. Maven `verify` passed with 9 unit and 26 integration tests; Compose configuration validated, but a full Compose stack was not run.

| Dimension | In-process Spring events | RabbitMQ with transactional outbox |
| --- | --- | --- |
| Execution | Same application JVM | Independent producer and consumer |
| Failure recovery | Listener execution may be lost across process restart | Committed outbox events can be retried |
| Delivery semantics | Local listener invocation | At-least-once delivery with idempotent processing |
| Complexity | Fewer moving parts | Broker configuration, retry and queue management |

### Skills to explain

- Spring application events and transactional event listeners.
- Producer, exchange, queue, consumer and broker acknowledgement.
- Transactional outbox and the database/broker dual-write problem.
- At-least-once delivery, idempotent consumers, retries and dead letter queues.
- Why notification events must be evaluated and delivered with user ownership and transaction consistency.
