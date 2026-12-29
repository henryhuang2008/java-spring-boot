# Stage 1–3 verification

## Stage 1 · Kafka acceptance

- `mvn test` passed with Java 21 and Spring Boot 3.5.6. Local Kafka and PostgreSQL started, Flyway applied migration V1, and the producer returned `202` only after a confirmed send. Validation returned `400`. A stopped Kafka broker returned `503`. The explicit `ORDERS_ADMISSION_OPEN=false` path returns `503` without publishing.
- The isolated three-broker cluster in `infra/compose-3-brokers.yaml` provisioned topics with replication factor three and `min.insync.replicas=2`. The API returned `202` after one broker stopped. With that broker still stopped, raising the test topic's minimum in-sync replicas to three caused the API to return `503`. The setting was restored to two and the isolated cluster was shut down.
- Both the primary and retry listeners reported `Thread.currentThread().isVirtual() == true` during live record processing.

## Stage 2 · Database writes and fleet rate

- Production is configured for a maximum of two simultaneous replicas, including rollout overlap. The 50-attempt-per-second fleet budget yields one permit every 40 milliseconds per replica. The 10-connection fleet budget yields a HikariCP maximum of five connections per replica.
- Concurrent submissions with the same order ID and different payloads both received `202`. PostgreSQL committed one row, and the losing payload appeared in the DLT as an Order Submission Conflict. A matching duplicate left one row.
- The reproducible load driver in `infra/load-check.js` sent 1,000 submissions in a two-second, 500-arrivals-per-second burst across two replicas. All 1,000 received `202`, all 1,000 rows were committed, and primary-topic lag returned to zero. The highest observed calendar-second commit count was 49. Four partitions with two primary listeners per replica distributed work evenly. No burst-time consumer-group rebalances appeared in the captured listener logs.
- In that load run, each replica had at most two primary listener threads that could enter a database transaction. There were no retry records in the run, so at most four primary write transactions could be active against the fleet's ten-connection limit. The pool size was five per replica.
- To simulate the database-commit/offset-commit crash window, the local consumer group was stopped and the committed offset for one stored order was reset by one record. Redelivery left one database row and the offset advanced again.
- With `-Djdk.tracePinnedThreads=short`, the two local replicas emitted monitor pinning warnings from Kafka client `Metadata` and `AbstractCoordinator` paths during listener startup. The captured logs contained eight and eleven warnings after the 1,000-order burst. The user chose to keep virtual-thread listeners and accept this observed behavior. Repeat the pinning check when the Kafka client version or listener concurrency changes.

## Stage 3 · Retry and dead letters

- A conflicting submission went directly to the DLT with the original topic, partition, offset, payload, and failure reason. The main-topic offset advanced after the DLT publish.
- During a local PostgreSQL outage, a submission entered retry topics with the first database failure time, next eligible time, and attempt count in headers. An eight-second test window exhausted into the DLT after a failed database attempt at the deadline. In a separate 30-second test window, PostgreSQL returned and the retry listener created the order automatically.
- Deterministic clock tests cover an old primary record receiving a full window from its first database failure, the next retry being clamped to the one-hour deadline, DLT routing after a failed attempt at that deadline, and a delayed successful attempt after the deadline. Unit tests also verify that permit denial on a retry record preserves its failure headers and does not forward it.
- Injected failed Kafka send futures for both retry and DLT publication raised errors before acknowledgment. An injected unconfirmed first forward showed that redelivery can start a new window. To simulate a crash after a confirmed DLT publish and before the source offset commit, the local source offset was reset by one record. The conflict was forwarded twice, the database still held one order, and the source offset advanced again. Operators should expect duplicate DLT records in this crash window.

The actual one-hour wall-clock outage and process termination inside the two commit gaps were represented by deterministic clock and offset-replay checks. The local broker and PostgreSQL were restored after the outage tests. Admission based on broker headroom, centrally persisted runtime budgets, and authorized DLT replay belong to Stage 4.
