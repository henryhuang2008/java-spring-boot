# Order intake operations

## Access and measurements

Set `ORDERS_OPERATOR_TOKENS` on every replica to comma-separated `name=token` entries. Use a secret manager and TLS at the ingress. Send `X-Operator-Token` or `Authorization: Bearer <token>` on `/internal/**` and `/actuator/prometheus`. The HTTP response is 401 without a token, 403 for an unknown token, and 503 when no tokens are configured. Keep the operator endpoint and Prometheus endpoint on a private network.

Scrape `/actuator/prometheus` every 15 seconds. Load [Prometheus rules](../infra/observability/alerts.yml) into Prometheus and route `severity: page` through Alertmanager. Set the alert destination and test it before rollout. The broker disk rule requires node exporter on each broker with the Kafka data volume labeled `mountpoint="/var/lib/kafka"`; change the selector to match the actual deployment. HikariCP metrics come from Spring Boot Actuator.

Inspect `orders_primary_lag`, `orders_retry_lag`, `orders_pending_oldest_age_seconds`, `orders_dlt_records`, `orders_write_attempts_total`, `orders_budget_refresh_age_seconds`, `orders_budget_fresh`, and `orders_admission_open`. For a fleet view, sum write-attempt rates and use the maximum lag/age across replicas because each replica measures the same Kafka groups. A healthy drain has falling lag and pending age, fresh budgets on both replicas, and no increasing DLT count.

## Change throughput or pause writes

1. `GET /internal/budget` on each running replica. Confirm both instance IDs appear in `reportedReplicas` with `fresh=true` and recent `refreshAgeSeconds`. Rows from replicas seen in the last day remain visible when stale; identify the currently running two replicas from the deployment. The maximum simultaneous replica count is two, including rollout overlap.
2. `PUT /internal/budget` with JSON `{"desiredTps":20}` to set the desired fleet TPS. Each replica applies `floor(desiredTps / 2)` permits per second within about five seconds. Positive values below the replica count are rejected. Check both local applied values after one refresh interval.
3. For maintenance, set `{"desiredTps":0}`. In-flight transactions finish; new database attempts wait in Kafka. Continue checking lag, pending age, broker disk, and admission. A 202 response still means Kafka accepted the submission.
4. Set a positive budget to resume. Confirm both replicas refresh and the backlog drains. A replica stops starting database attempts if its last successful central budget refresh becomes more than 30 seconds old. Resolve PostgreSQL access and verify the refresh age and applied value before treating the pause as cleared.

The desired value is stored in PostgreSQL `order_capacity`; `order_capacity_applied` stores each instance's last reported value. Rotate operator tokens through deployment secrets. Changing a token requires a replica restart.

## Admission pressure and outages

Admission closes with 503 when measured primary lag, retry lag, retained DLT count, or oldest pending age reaches its configured threshold, or when backlog measurement is stale for 30 seconds. It reopens automatically after the backlog falls below the thresholds and a fresh measurement is available. Tune `ORDERS_MAX_PRIMARY_LAG`, `ORDERS_MAX_RETRY_LAG`, `ORDERS_MAX_DLT_RECORDS`, and `ORDERS_MAX_PENDING_AGE` from the measured storage and outage envelope. These record-count limits reserve Kafka space conservatively; the broker disk alert remains an independent safeguard. `ORDERS_ADMISSION_OPEN=false` is a manual close.

During a PostgreSQL outage, accepted records remain in Kafka and retry processing continues within the recovery window when the database returns. Check broker disk and topic retention before allowing intake to continue. During broker loss, verify that the producer can still confirm sends with the configured replication and minimum ISR. A 503 means the request was not confirmed; callers may retry with the same order ID.

## DLT triage and replay

Inspect `orders-topic-dlt` with a Kafka consumer using `print.partition=true`, `print.offset=true`, and `print.headers=true`. Record the DLT partition and offset, failure reason, original topic/partition/offset, order ID, and payload. Resolve the cause before replay. Order Submission Conflicts are terminal and the replay endpoint rejects them with 409.

For a selected eligible record, `POST /internal/dlt/{partition}/{offset}/replay` with the operator token. Replay returns 503 while intake, the budget refresh, or the positive write budget is paused. Otherwise, it writes an audit request, republishes the original payload and order ID to the primary topic with fresh recovery timing, and marks the audit published after Kafka confirms. The DLT record remains in Kafka. Verify `order_replay_audit` (`operator_name`, DLT location, `requested_at`, `published_at`) and check that the order appears once. Multiple replays may publish multiple Kafka records; database idempotency keeps one row. If publication or the final audit update is uncertain, inspect Kafka and the audit row before retrying. Keep replay batches within the available fleet budget and backlog headroom.

## Planning defaults and production sizing gate

| Parameter | Planning default |
| --- | ---: |
| Simultaneous replicas, including rollout overlap | 2 |
| Fleet attempted writes | 50/s |
| Fleet PostgreSQL connections | 10 |
| Usable Kafka data volume per broker | 1 TiB |
| Planned PostgreSQL outage | 1 hour |
| Primary and retry retention | 7 days each |
| DLT investigation and retention window | 30 days |
| Admission primary lag / retry lag / DLT records / oldest pending age | 100,000 / 100,000 / 1,000,000 / 30 minutes |
| Broker free-space alert reserve | 20% |

These are planning values supplied in place of production measurements. The local two-replica burst verified 1,000 accepted orders at 500 arrivals/s for two seconds and a peak 49 commits/s with the 50-attempt/s budget and ten fleet connections. It does not establish production PostgreSQL capacity.

For a conservative storage worksheet, assume 2 KiB per retained Kafka record, 50 records/s sustained on each of the primary and three retry topics for seven days, and 50 records/s on the DLT for 30 days. That is about 231 GiB for primary plus retries and 247 GiB for DLT, or 478 GiB of replicated data on each broker when replication factor is three across three brokers. A 1 TiB usable volume leaves about 53% free before Kafka internal topics and filesystem overhead. If actual p99 bytes, DLT arrival rate, partition replicas, or retention differ, recalculate. A 100,000-record lag takes about 33 minutes to drain at 50 writes/s with no new arrivals; 200,000 combined records take about 67 minutes. Intake at the full write rate cannot drain a backlog, so reserve processing capacity or close intake during recovery.

Before production rollout, measure sustained PostgreSQL TPS, peak backlog and drain time with two replicas, broker usable disk and record sizes, and the required outage and DLT investigation windows. Confirm that retention exceeds outage plus drain plus response time, and adjust the budget, topic retention, disk capacity, lag thresholds, and alert threshold to the measurements. Deploy a broker node exporter and confirm its mountpoint label matches the disk alert rule. Verify the production alert destination and rerun the DLT delivery test there.

Budget, replay, and processing metrics endpoints run on the consumer application, default port 8081. The API listens on port 8080. The two-replica processing limit applies to consumers. API pools default to two PostgreSQL connections per replica in addition to the consumer fleet budget.
