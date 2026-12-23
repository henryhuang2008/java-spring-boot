# Next Extension 2 — Budget Alerts and Reliable Notifications

**Status:** Planned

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

- [ ] Add a pure Java budget-alert policy and test the exact threshold, below/above threshold, missing budget, and decimal amounts.
- [ ] Identify affected months/categories on expense creation, replacement, deletion, and budget replacement. Category or month moves must consider the old and new values where relevant.
- [ ] Evaluate spending against the authoritative PostgreSQL data within the write transaction. Do not consume a cached monthly summary for alert decisions.
- [ ] Serialize relevant concurrent mutations for the owner in a consistent lock order, or use a transaction strategy that guarantees threshold detection when concurrent expenses together cross 90%.

**Completion criteria:** The rule is deterministic, user-scoped, and correct for simultaneous writes, month boundaries, and budget changes.

## 2. In-process Spring events

- [ ] Define an immutable budget alert event with a unique event ID, owner ID, category ID, month, spending/limit snapshots, and timestamp.
- [ ] Publish the event with `ApplicationEventPublisher` when the threshold qualifies.
- [ ] Use `@TransactionalEventListener(phase = AFTER_COMMIT)` to start notification delivery only after the originating transaction succeeds. Use a separate write transaction for notification persistence.
- [ ] Store notifications in PostgreSQL, adding a new Flyway migration with owner constraints, an event ID uniqueness constraint, and a rule preventing duplicate 90% alerts for the same owner/category/month.
- [ ] Retain enough category and financial snapshot data to display historical notifications without loading live entities. Preserve the existing category deletion rules.
- [ ] Demonstrate why an in-process event alone can be lost if the application stops after committing the originating write but before delivery.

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

- [ ] Define a queue topology for budget-alert events, including a durable exchange, queue, and dead letter queue.
- [ ] Add a versioned Flyway migration for an outbox table. Persist the alert event and any affected data in the same transaction. Enforce a unique owner/category/month/alert-type occurrence so concurrent qualifying writes cannot enqueue multiple alerts.
- [ ] Add an outbox publisher with bounded polling, safe multi-instance claims or leases, publisher confirmation, and retry backoff.
- [ ] Mark messages published only after broker confirmation. A temporary broker outage must leave committed alerts pending for retry.
- [ ] Implement a RabbitMQ consumer that creates the notification transactionally using the event ID and rule uniqueness constraints, then acknowledges the message after successful persistence.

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

- [ ] Distinguish publisher retry (outbox to broker) from consumer retry (broker to notification persistence).
- [ ] Configure bounded consumer retry and a dead letter queue for events that continue to fail. Avoid endless immediate requeueing.
- [ ] Test publisher failure before confirmation, retry after broker recovery, and the possibility of a publisher crash after confirmation but before marking the outbox row.
- [ ] Test consumer failure before commit, redelivery, and duplicate delivery after a successful commit.
- [ ] Verify that deduplication is enforced by database constraints as well as application logic.
- [ ] Record error details and event IDs in logs without exposing JWTs, passwords, or sensitive financial payloads.

## 5. Owner-scoped notification API

| Method | Endpoint | Behavior |
| --- | --- | --- |
| GET | `/api/notifications` | Return the authenticated user's notifications in a paginated, stable order |
| PATCH | `/api/notifications/{id}/read` | Mark an owned notification as read; repeated requests are idempotent |

- [ ] Add notification entities, repositories, transactional services and record DTOs. All reads and updates must include the authenticated user's ID.
- [ ] Return 404 for nonexistent or other-user notification IDs, 401 for missing/invalid authentication, and 204 for successful mark-as-read requests.
- [ ] Document the API and response examples in OpenAPI so alerts can be inspected through Swagger UI locally.

The notifications are stored and viewed inside the expense tracker. External email, SMS, or push delivery can be designed separately if needed.

## 6. Integration and comparison

- [ ] Use PostgreSQL and RabbitMQ Testcontainers and real authenticated HTTP requests.
- [ ] Test 89.99%, exactly 90%, overspending, no budget, budget reduction, expense updates across months, and two concurrent expenses that together cross the threshold.
- [ ] Verify committed writes create notifications and failed writes or rollbacks do not.
- [ ] Verify two accounts with identically named categories receive only their own alerts.
- [ ] Test broker outage/recovery, consumer retry, dead letter routing, and duplicate message delivery.
- [ ] Compare the in-process and broker implementations under normal operation and deliberate failure. Record delivery latency, durability, retry behavior, duplicate handling, and infrastructure overhead.
- [ ] Run `./mvnw verify`, exercise the real Docker Compose stack, update README and `todo.md`, and create `docs/notifications-notes.md`.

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
