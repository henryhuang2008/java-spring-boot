# Budget alert notifications

## Rule and transaction

The alert rule compares `spent × 100` with `limit × 90` using `BigDecimal`. Spending uses the first day of the month inclusive and the first day of the next month exclusive. Expense and budget writes lock the owner row before changing category or expense data. This serializes concurrent writes for one owner, so the second transaction sees the first transaction's committed spending before evaluating the threshold. The service flushes JPA changes before querying PostgreSQL for the authoritative total. A qualifying write inserts a unique alert event in the same transaction. A failed or rolled-back write leaves no event.

`V3__budget_alerts.sql` adds event and notification tables. Unique `(user_id, category_id, month_year)` constraints keep one alert per owner, category, and month. The records store the category name and financial snapshot, so a later budget or category change does not rewrite the alert. The notification API always filters by the authenticated owner ID.

## Delivery modes

The default local mode publishes a Spring application event. An `AFTER_COMMIT` listener calls a separate `REQUIRES_NEW` transaction to insert the notification. A listener that fails or an application shutdown between the originating commit and listener completion can leave a committed alert event pending. Local mode has no automatic background replay. Switching to RabbitMQ mode allows its outbox publisher to replay pending rows.

RabbitMQ mode uses the same committed event row as a transactional outbox. The scheduled publisher selects up to 20 due rows with `FOR UPDATE SKIP LOCKED`, which prevents two application instances from publishing the same row simultaneously. It marks a row published only after broker confirmation. On failure, it increments the attempt count and schedules a retry with a delay capped at 60 seconds. A crash after confirmation but before the database update can publish the same event again. The consumer inserts with `ON CONFLICT DO NOTHING`, backed by event ID and owner/category/month constraints. A successful database transaction completes before RabbitMQ acknowledges the message. Consumer failures are retried three times with bounded delays, then rejected to the dead letter queue.

| Property | Local Spring event | RabbitMQ and outbox |
| --- | --- | --- |
| Normal path | Listener writes after commit in the application process | Publisher sends confirmed message, then consumer writes |
| Broker dependency | None | RabbitMQ and a running consumer |
| Process restart | Pending event remains in PostgreSQL but local mode does not replay it | Publisher retries pending event rows |
| Duplicate delivery | Database uniqueness keeps one notification | Database uniqueness keeps one notification |
| Delivery latency | Usually within the committing request | Depends on poll interval and broker availability |

The broker path has more infrastructure and asynchronous delivery. The local path is the default for learning and local development. The tests cover threshold behavior, authenticated API access, duplicate publication, broker outage and recovery, and dead letter routing. They do not yet cover a forced consumer database failure or an exact publisher crash between broker confirmation and committing `published_at`. Republish testing simulates the latter state by clearing `published_at` after delivery.
