# Order intake implementation plan

## Current architecture

The project contains two independent applications, `api` and `consumer`. Each has its own Maven dependencies, application configuration, and order message classes. The root Maven file is a build convenience and contains no shared runtime code.

```text
Client → API OrderController → OrderPublisher → Kafka orders-topic
Kafka orders-topic → Consumer OrderConsumer → CapacityManager
                  → OrderWriteService → OrderStore → PostgreSQL
```

The API validates requests and returns 202 after Kafka confirms publication. Validation errors return 400. Unconfirmed Kafka sends return 503 and callers retry with the same order ID and payload. The API requires no database and runs no Kafka listener.

The consumer runs as a background process with no HTTP server. It reads Kafka, waits for its write budget, then creates or verifies an order in one database transaction. Matching duplicates leave one row. Conflicting payloads go directly to the DLT. Offsets advance after database commit or confirmed Kafka recovery publication.

Database failures use retry topics with exponential delays starting at two seconds and capped at five minutes. The default recovery window is one hour from the first retryable database failure. An actual failed attempt at or after the deadline goes to the DLT. A zero budget or budget stale for more than 30 seconds pauses new attempts.

## Retained processing features and code locations

All database processing features live in the consumer project.

| Feature | Implementation | Required behavior |
| --- | --- | --- |
| Duplicate and conflict protection | [OrderWriteService.createOrVerify](../consumer/src/main/java/orderintake/service/OrderWriteService.java) and [OrderStore](../consumer/src/main/java/orderintake/repository/OrderStore.java) | Insert or compare the existing JSON payload inside one transaction. Matching duplicates succeed with one row. A different payload for the same ID raises `OrderSubmissionConflictException`. |
| Database uniqueness | [V1 migration](../consumer/src/main/resources/db/migration/V1__create_orders.sql) | PostgreSQL enforces the order ID primary key. The repository uses `ON CONFLICT DO NOTHING` before checking the existing payload. |
| Write rate limits | [CapacityManager.refresh and acquirePermission](../consumer/src/main/java/orderintake/service/CapacityManager.java) | Divide the persisted fleet budget across the configured maximum consumer replicas. Use one shared local Resilience4j limiter for primary and retry attempts. |
| Zero and stale budget pauses | [CapacityManager.acquirePermission, capacityPause, and isFresh](../consumer/src/main/java/orderintake/service/CapacityManager.java) | Require a fresh positive budget before database attempts. Zero pauses processing. More than 30 seconds without successful refresh also pauses processing. Fresh positive values allow processing to resume. |
| Central budget storage | [CapacityStore](../consumer/src/main/java/orderintake/repository/CapacityStore.java) and [V2 migration](../consumer/src/main/resources/db/migration/V2__order_operations.sql) | Refresh the desired budget every five seconds and record each consumer's applied allocation. Operators change the database value directly. |
| Retry timing and routing | [OrderRecovery.timeUntilEligible and publishRetryOrDeadLetter](../consumer/src/main/java/orderintake/service/OrderRecovery.java) | Preserve the first retryable failure time, increment failure attempts on failed writes, and carry the next eligible time through confirmed retry publications. |
| Dead letters | [OrderRecovery.publishDeadLetter and publish](../consumer/src/main/java/orderintake/service/OrderRecovery.java) | Send conflicts directly to `orders-topic-dlt`. Send exhausted retryable failures there after a failed attempt at or beyond the recovery deadline. Preserve payload, original Kafka coordinates, and failure metadata. |
| Processing and acknowledgment | [OrderConsumer](../consumer/src/main/java/orderintake/consumer/OrderConsumer.java) | Check retry eligibility and capacity before writing. Defer on the current topic when waiting. Acknowledge after transaction commit or confirmed retry/DLT publication. |

Capacity pauses do not increase failure counters or change the first failure time. The recovery window begins at the first retryable database failure, even for an older primary record. A delayed attempt can still succeed after the recovery deadline. Deadline expiry routes to DLT only when the attempted write fails.

Kafka delivery is at least once. A crash after database commit or confirmed forwarding and before offset commit can cause redelivery. Database idempotency prevents extra order rows, while duplicate retry or DLT records remain possible. An unconfirmed first retry forward can cause redelivery to establish a later first failure time.

### Verification during refactoring

Preserve the behavior covered by `OrderWriteServiceTest`, `CapacityManagerTest`, `OrderRecoveryTest`, and `OrderConsumerTest` in `consumer/src/test/java/orderintake`. Both projects have `OrderSerializationCompatibilityTest` to check the retained Kafka type token. API request validation and publication outcomes are covered by `OrderControllerTest`.

For changes to application boundaries or dependencies, verify that the API can accept an order with PostgreSQL unavailable, that the standalone consumer later stores it once, and that the consumer opens no listening ports. Record actual checks in [verification.md](verification.md). Folder moves must preserve these features unless the user explicitly changes the scope.

## Independent projects

| Project | Responsibilities |
| --- | --- |
| `api` | Controller, publisher, request validation, Kafka confirmation |
| `consumer` | Listener, write service, JDBC repositories, Flyway, write budget, retry and DLT handling |

Both projects own an `OrderSubmission` record with the same JSON fields. The Kafka type mapping retains the original header token so existing messages remain readable. Contract changes must be compatible in both projects.

## Operations and limits

The initial consumer budget is 50 attempted writes/s and ten database connections across a maximum of two simultaneous consumer replicas, including rollout overlap. One consumer still receives the allocation for one of those two slots. Change `order_capacity.desired_tps` in PostgreSQL for runtime throttling. Zero pauses writes.

Provision four partitions on all five order topics. Production uses replication factor three, minimum ISR two, and producer acks all. Seven-day primary/retry retention and 30-day DLT retention are planning defaults. Measure production database capacity, record sizes, storage, and drain time before rollout.

The simplified architecture removes operator HTTP endpoints, automatic backlog admission, HTTP metrics, and HTTP replay. Use Kafka tools and consumer logs for inspection. Earlier stage verification describes the previous application design and remains historical evidence.
