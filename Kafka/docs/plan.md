# Implementation Plan: Kafka Traffic Smoothing, Rate Limiting & Dead Letter Queues (Java 21 & Spring Boot 3)

## 1. Executive Summary

Build an asynchronous order intake pipeline using Java 21, Spring Boot 3, Apache Kafka, Resilience4j, and PostgreSQL. Kafka buffers request bursts, and consumers process orders within a fleet-wide database budget. The API returns `202 Accepted` after Kafka confirms publication. Accepted submissions are processed at least once within the configured Kafka durability and retention limits.

### Core Objectives

- **Traffic smoothing.** Absorb bursts in Kafka and pace attempted PostgreSQL writes across the consumer fleet.
- **Java 21 runtime efficiency.** Use virtual threads for listener work and blocking database I/O. Check rate-limiter permits immediately and defer work when capacity is exhausted.
- **Dynamic throughput control.** Let operators change the desired fleet-wide write budget and see the budget each replica has applied.
- **Fault recovery.** Retry transient database failures automatically for one hour and retain terminal failures in Kafka for inspection and authorized replay.

## 2. Target Architecture & Data Flow

### Separate API and consumer processes

The Maven modules `api` and `consumer` produce independent executable JARs. They share entities and infrastructure through `core`. The API accepts orders and publishes to Kafka. The consumer reads records and writes orders to PostgreSQL. Budget and replay endpoints run on the API port. The consumer management port exposes health and metrics. The two-replica processing limit and fleet budgets apply to consumers. API database pools are sized separately.

### Order request workflow

```text
Client → OrderController → OrderAdmission → OrderPublisher
       → Kafka orders-topic → OrderConsumer → CapacityManager
       → OrderWriteService → OrderStore → PostgreSQL
```

1. The controller validates the request and checks admission.
2. The publisher sends the order to Kafka using `orderId` as the key. The API returns `202 Accepted` after Kafka confirms publication.
3. The consumer reads the order asynchronously and checks the database write budget.
4. The write service uses the repository to insert the order or verify an existing order in a transaction.
5. The consumer acknowledges the Kafka record after the transaction commits or a recovery publication is confirmed.

### Failure paths

- Closed admission or unconfirmed Kafka publication returns `503`. Clients retry with the same order ID and payload.
- A database failure sends the order through retry topics. A failed attempt at or beyond the recovery deadline sends it to the dead-letter topic.
- The same order ID and payload leave one database row. A different payload for an existing ID goes directly to the dead-letter topic.
- A depleted write budget defers the record on its current topic without counting a database failure.

### Ingestion and Kafka durability

1. Validate each Order Submission using an immutable Java record. Require a stable, client-supplied `orderId` and use it as the Kafka key. Clients retry an uncertain response with the same order ID and payload.
2. Publish to `orders-topic`. Return `202 Accepted` only after Kafka confirms the publish. Return a retryable error if admission is closed or publication cannot be confirmed. Order creation occurs asynchronously.
3. Use replication factor `3`, `min.insync.replicas=2`, and producer `acks=all` for the primary, retry, and dead-letter paths in production. Acceptance can continue through one broker outage while two replicas remain in sync. Provision four matching partitions and explicit topic names for `orders-topic`, `orders-topic-retry-*`, and `orders-topic-dlt`.
4. Size primary and retry retention for peak backlog, the planned outage, and backlog drain time. Monitor the oldest unprocessed record and broker disk headroom. Temporarily reject new submissions when the admission threshold is reached so accepted work has space to drain.

### Consumption, database limits, and idempotency

1. Use virtual-thread record listeners. Start testing with `max.poll.records=20` and `max.poll.interval.ms=300000`. Tune polling, listener concurrency, and database and producer timeouts against the lowest supported write rate and the burst test.
2. Use a shared Resilience4j permit budget within each replica for primary, retry, and replay processing. The first load test targets **50 attempted write transactions per second across the fleet**. Set production write and connection limits from measured PostgreSQL capacity. The maximum simultaneous replica count is two, including rollout overlap. Allocate both limits across those replicas and size each HikariCP pool within its allocation.
3. When a permit is unavailable, defer the record on its current topic and keep polling while consumption is paused. Defer before attempting the database write or entering failure recovery.
4. Enforce a unique `orderId` in PostgreSQL and decide the outcome in the same transaction. V1 supports one create operation per order ID. The first transaction to commit establishes the order details. A later match succeeds as a duplicate. A different payload for the same ID is a permanent Order Submission Conflict. Retry topics can let a later submission overtake an earlier one, so dependent order lifecycle operations require a separate ordering decision.
5. Advance the source offset only after the PostgreSQL transaction commits or Kafka confirms publication to the retry or dead-letter topic. A crash after either operation and before offset commit can cause redelivery. The same transaction-level idempotency applies to normal delivery, retries, and replay.

### Automatic recovery and dead letters

- Start the recovery window at the first retryable database failure. Carry that timestamp through confirmed retry publications. A crash before the first confirmed forward can extend the window because Kafka can redeliver the source record.
- Delay retries by 2, 4, and 8 seconds, then double each delay up to five minutes. If the next delay would cross the one-hour deadline, schedule the final opportunity at the deadline. Capacity waits can push the actual attempt later and leave the failure attempt count unchanged.
- Route permanent failures directly to `orders-topic-dlt`. Route a retryable database failure there only after an actual attempt fails at or beyond the deadline. Evaluate the deadline using the first failure timestamp and the time of the failed attempt.
- Use Kafka as the source for dead-letter inspection and alerts, including during a PostgreSQL outage. Retain the original payload, source topic, partition and offset, failure reason, and recovery timestamps. Alert on DLT arrivals and retain the original records for the configured retention period.
- Let authorized operators replay selected DLT records. Preserve the original order ID and payload, start a fresh recovery window, and record the operator and the original DLT topic, partition, and offset. Replayed submissions go through the same database budget and idempotency checks. Order Submission Conflicts are ineligible for replay.

### Runtime controls and observability

- A secured internal endpoint writes one centrally persisted desired fleet budget. Replicas apply their respective allocations locally and report their applied values so operators can verify a change across the fleet and after restarts.
- Require a fresh budget before a replica begins database work. If the budget cannot be refreshed for 30 seconds, pause new database writes and continue polling. Resume processing when a fresh positive budget is available.
- Treat an explicit zero budget as a maintenance pause. In-flight transactions finish, and new attempts wait. Intake can continue within the Kafka admission limits.
- Track lag and oldest unprocessed record age across primary and retry topics, broker disk headroom, database write attempts, HikariCP utilization, applied budget and freshness, and new DLT records.

## 3. Phased Delivery Plan

### Phase 1 · Java 21 and infrastructure setup

Pin the Java 21 toolchain and a Spring Boot 3 release at 3.2 or later. Add Spring Kafka, Resilience4j, and PostgreSQL support. Set up the order schema, Kafka topology, record contracts, and producer acceptance flow. Configure virtual threads with `spring.threads.virtual.enabled=true` and verify the listener executor in the running application.

**Exit criteria.** The service builds on Java 21, connects to Kafka and PostgreSQL, and returns `202` only after a confirmed publish. Production-like Kafka accepts through a single broker outage when two replicas remain in sync.

### Phase 2 · Consumer processing and rate limiting

Implement transactional order creation and duplicate and conflict handling. Bound database write attempts and connections across replicas. Keep consumers polling during capacity pauses and verify poll timing and virtual-thread behavior under load.

**Exit criteria.** At the initial 50-attempts-per-second fleet target, burst traffic drains without unexpected rebalances or excess database connections. Concurrent submissions and redeliveries produce one Order per ID with deterministic outcomes after the first commit.

### Phase 3 · Non-blocking retry and dead-letter handling

Implement deadline-aware retry routing, confirmed retry and DLT publication, failure classification, and Kafka-based failure inspection. Exercise the retry window against both recoverable and sustained database outages.

**Exit criteria.** A recovered database processes eligible submissions automatically. Permanent failures and retryable failures at or beyond the one-hour deadline reach the DLT. A failed handoff leaves the source record eligible for redelivery.

### Phase 4 · Dynamic controls, observability, and production verification

Persist the desired budget, report the applied budget by replica, and implement zero-budget and stale-budget pauses. Add admission guardrails, dashboards, incoming DLT alerts, and the authorized replay procedure. Set the production limits and retention from measured load and drain time.

The initial planning defaults are 50 attempted writes/s and ten database connections across at most two replicas, 1 TiB usable Kafka storage per broker, a one-hour database outage, seven-day primary/retry retention, and a 30-day DLT investigation window. Admission initially closes at 100,000 primary lag, 100,000 retry lag, 1,000,000 retained DLT records, or 30 minutes of pending age. Alert when broker free space falls below 20%. These values require staging measurement and adjustment before production rollout; see [operations](operations.md) for the storage calculation.

**Exit criteria.** Operators can verify a fleet-wide change without a restart, pause and resume writes, and replay an eligible DLT record safely. Staging verification covers broker and database outages, crash recovery, admission thresholds, and load at the maximum replica count.

## 4. Risk Mitigation & Production Readiness

| Risk | Guardrail | Verification |
| --- | --- | --- |
| Duplicate or conflicting submissions | Enforce PostgreSQL uniqueness and transactional outcome checks | Race matching and conflicting submissions, crash after a commit, and replay twice. Verify one Order and the expected outcomes |
| Broker outage or failed retry publication | Require confirmed writes and advance source offsets after a durable outcome | Lose a broker, fail a forward, and interrupt the process after publication but before the offset commit |
| Database overload or unexpected consumer rebalance | Bound aggregate attempts and connections, use immediate permits, and keep polling while paused | Run the 10× burst test at the maximum replica count and the minimum active rate. Measure drain time, poll intervals, and peak HikariCP usage |
| Virtual-thread pinning | Verify the actual listener executor and tune concurrency for Java 21 | Check listener threads and run a load test with `-Djdk.tracePinnedThreads=short` |
| Accepted work ages out or fills broker disks | Size retention and storage for the recovery envelope and shed new intake at the admission threshold | Exercise admission close and reopen, measure drain time, and verify retained work remains processable |
| DLT records go unnoticed | Alert on Kafka DLT arrivals independently of PostgreSQL | Produce a synthetic terminal failure during a database outage and verify alert delivery within one minute |
| Replicas use stale or inconsistent budgets | Report applied budgets and pause new writes on stale configuration or a zero budget | Change the rate, restart replicas, interrupt configuration refresh, and confirm pause and resume behavior |

## Related Documents

- [Implementation checklist](todo.md)
- [Order Intake glossary](GLOSSARY.md)
- [ADR 0001 · Accept order submissions asynchronously](adr/0001-accept-order-submissions-asynchronously.md)
- [ADR 0002 · Budget database writes across replicas](adr/0002-budget-database-writes-across-replicas.md)
- [ADR 0003 · Keep dead letters in Kafka](adr/0003-keep-dead-letters-in-kafka.md)
