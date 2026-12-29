# Kafka Order Intake Implementation Checklist

Use the [implementation plan](plan.md) for the agreed behavior and the [glossary](GLOSSARY.md) for order terminology. Check off a phase's exit criteria with test or staging evidence.

## Phase 1 · Java 21 and infrastructure setup

### Build and provision

- [x] Pin Java 21 and a Spring Boot 3 release at 3.2 or later. Add Spring Kafka, Resilience4j, JDBC, and PostgreSQL dependencies and configure the Java 21 toolchain in CI.
- [x] Enable `spring.threads.virtual.enabled=true`. Verify `Thread.currentThread().isVirtual()` inside the primary listener and repeat for retry listeners when they are added. The primary listener reported `true`. The retry listener check belongs to Phase 3.
- [x] Start Kafka and PostgreSQL for local development and integration tests. Create the Order schema with a unique `orderId` and document how to apply its migration.
- [x] Define `orders-topic`, the explicitly named retry topics, and `orders-topic-dlt`. Align partition counts for partition-preserving forwards. Configure production replication factor `3`, `min.insync.replicas=2`, and `acks=all` for ingestion, retry, DLT publication, and replay.
- [x] Define the immutable Order Submission payload, retry headers, and DLT metadata. Include the client-supplied `orderId`, the original Kafka coordinates, and the timestamps needed for recovery and diagnosis.

### Implement and verify acceptance

- [x] Validate incoming order IDs and payloads and publish using `orderId` as the Kafka key. Wait for the send result before returning `202 Accepted`.
- [ ] Specify retryable HTTP responses for unconfirmed publication and closed admission. Document that clients reuse the same `orderId` and payload after an uncertain outcome. Publication failure handling is implemented. Admission control is Phase 4 work.
- [ ] Test successful publication, validation failure, send failure, and timeout with an uncertain publish result. In a production-like Kafka environment, verify acceptance with one broker down and retryable intake errors when the required in-sync replica count is unavailable. Local success, validation, and broker-down response checks passed. The three-broker check remains.

**Exit criteria.** The service builds on Java 21, the producer and listeners connect, and acceptance follows confirmed Kafka publication. [Acceptance ADR](adr/0001-accept-order-submissions-asynchronously.md)

## Phase 2 · Consumer processing and rate limiting

The primary listener, PostgreSQL order write, local write and connection budgets, and capacity deferral are implemented. Local checks confirmed one row after duplicate delivery, six burst records drained at one attempted write per second, virtual-thread execution, and offset advancement after a committed write. The full Phase 2 exit criteria remain open.

### Implement transactional order handling

- [ ] Use synchronous record listeners. Advance the source offset after a committed PostgreSQL outcome. Verify the chosen acknowledgment mode with the retry and DLT recovery path before enabling those paths.
- [ ] Create the Order and resolve duplicate or conflicting payloads in one transaction. Verify one row for an order ID under concurrent submissions. Verify the first committed payload wins and a later differing payload becomes an Order Submission Conflict.
- [ ] Test a crash between database commit and offset commit. Verify redelivery resolves as a duplicate and the consumer can advance its offset.

### Bound rate, connections, and poll time

- [ ] Define the maximum simultaneous replica count, including any overlap during rollouts. Derive local Resilience4j allocations and HikariCP pool sizes so their sums stay within the fleet-wide write and connection budgets.
- [ ] Share the permit budget across all listeners in each replica. Acquire a permit immediately before each transaction attempt. Include primary, retry, and replay attempts in the same budget as those paths are enabled.
- [ ] Verify deferral of an already-fetched record when a permit is unavailable. Test a synchronous record listener with manual acknowledgment, `asyncAcks=false`, and `nack(Duration)` or an equivalent pause-and-seek implementation. Verify prior completed records are acknowledged, the deferred record and poll tail remain eligible on their current topic, polling continues, and no retry attempt is charged.
- [ ] Start with `max.poll.records=20` and `max.poll.interval.ms=300000`. Tune `pollTimeout`, deferral timing, listener concurrency, and database and Kafka send timeouts. Check that capacity pauses preserve polling and that resume timing supports the intended write rate.
- [ ] Load-test at 50 attempted write transactions per second across the fleet. Run a 10× ingestion burst at the planned replica ceiling. Record aggregate attempts, short-window peaks, HikariCP use, poll gaps, rebalances, lag, and drain time. Check aggregate connections against the database budget and use 80% peak HikariCP utilization as the initial pool headroom target.
- [ ] Run the virtual-thread load test with `-Djdk.tracePinnedThreads=short`. Verify the listener executor and investigate pinning or starvation at the selected concurrency.

**Exit criteria.** The fleet stays within its configured write and connection budgets, the backlog drains, and capacity waits do not trigger error recovery or unexpected rebalances. [Database capacity ADR](adr/0002-budget-database-writes-across-replicas.md)

## Phase 3 · Non-blocking retry and dead-letter handling

### Implement the recovery policy

- [ ] Classify retryable PostgreSQL failures and permanent failures. Route permanent Order Submission Conflicts directly to the DLT.
- [ ] Carry the first retryable failure timestamp and next eligible attempt time in the retry record. Base the one-hour deadline on that failure timestamp so age in the primary backlog does not shorten the window.
- [ ] Schedule delays of 2, 4, and 8 seconds, then double up to five minutes. If a delay would cross the deadline, schedule the next opportunity at the deadline. Route a transient failure to the DLT only after an actual attempt fails at or beyond the deadline.
- [ ] Wire explicitly provisioned retry topics and consumer group IDs. Verify that delayed records wait while consumers continue polling and that retry and DLT sends advance source offsets only after Kafka confirms publication.
- [ ] Preserve the original order payload and Kafka coordinates, failure reason, and recovery timestamps in the DLT. Verify an operator can inspect them while PostgreSQL is down.

### Exercise failure and recovery paths

- [ ] Test a database recovery before the deadline, a transient failure at or beyond the deadline, and a delayed final attempt that succeeds after the database recovers. Test a record that waited more than an hour on the primary topic before its first database failure.
- [ ] Test capacity pauses on both primary and retry topics. Verify that a permit denial leaves retry counters and the recorded first failure time unchanged.
- [ ] Inject retry and DLT publish failures and a crash after a confirmed forward but before the offset commit. Verify the source remains eligible for redelivery when appropriate, duplicate forwards are safe, and only one Order is created. Verify the window extension when a crash happens before the first failure timestamp is durably forwarded.

**Exit criteria.** Recoverable submissions can complete automatically, terminal failures are visible in Kafka, and failure or duplication during a handoff leaves accepted work processable. [Dead-letter ADR](adr/0003-keep-dead-letters-in-kafka.md)

## Phase 4 · Dynamic controls, observability, and production verification

### Implement controls and runbooks

- [ ] Implement the secured budget endpoint and persist the desired fleet budget centrally. Report desired and applied values, replica identity, and the age of each replica's last successful refresh.
- [ ] Require a fresh budget at startup. Pause new attempts after 30 seconds without refresh and resume on a fresh positive budget. Treat zero as a maintenance pause and allow in-flight transactions to finish.
- [ ] Add dashboards and alerts for consumer lag, oldest unprocessed record age, broker disk headroom, aggregate write attempts, HikariCP pool pressure, budget freshness, and DLT arrivals. Test DLT alert delivery within one minute while PostgreSQL is unavailable.
- [ ] Measure peak backlog, drain time, PostgreSQL capacity, and Kafka storage requirements. Set production write and connection budgets, primary and retry retention, DLT retention, and admission thresholds from those measurements and the required investigation window.
- [ ] Implement temporary intake rejection at the admission threshold and recovery when Kafka has headroom. Verify the transition while a database outage or maintenance pause prevents new writes.
- [ ] Implement authorized replay of selected DLT records. Audit the operator and original DLT topic, partition, and offset. Republish the original payload and order ID, clear the prior recovery timing for a fresh window, and retain the original DLT record. Exclude Order Submission Conflicts.
- [ ] Write operator steps for throttling, maintenance pause and resume, admission pressure, DLT triage, and bounded replay. Include how to verify each replica's applied budget and check that the backlog is draining.

### Verify production readiness

- [ ] Change the fleet budget under load, restart a replica, and simulate a configuration service interruption. Verify applied values, pause after stale configuration, and recovery on refresh. Test a zero-budget pause with accepted submissions queued in Kafka.
- [ ] Exercise admission close and reopen, single-broker loss, a database outage through the retry window, and a consumer restart with pending records. Verify existing accepted work remains available and completed orders stay unique.
- [ ] Replay an eligible dead letter twice and verify one Order. Check the audit entry and fresh recovery window. Verify a conflicting submission is ineligible for replay.
- [ ] Record the tested deployment limits, load measurements, retention settings, admission thresholds, and alert results before production rollout.

**Exit criteria.** Operators can verify controls, pause and resume processing, and replay eligible records. The tested database, Kafka, and recovery limits support the planned burst and outage envelope.
