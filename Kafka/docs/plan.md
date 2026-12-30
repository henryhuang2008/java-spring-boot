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
