# Optional Extension — Observability with Metrics and Tracing

**Status:** Planned

**Goal:** Learn to identify latency, errors, and resource bottlenecks in the expense tracker using Spring Boot Actuator, Micrometer, Prometheus, Grafana, OpenTelemetry, and Jaeger.

The application already has health/readiness checks, structured logs, and request correlation IDs. This extension builds on those capabilities, the [virtual threads benchmark](virtual-threads-benchmark.md), and [AGENTS.md](../AGENTS.md). If caching and notifications are implemented first, include their operational metrics where applicable.

## 1. Define the telemetry and baseline

| Signal | Purpose | Expense tracker example |
| --- | --- | --- |
| Metrics | Measure trends across many requests | Request rate, latency, error rate, JDBC connection usage |
| Traces | Follow the stages of an individual request | HTTP request, budget summary computation, database query |
| Logs | Record contextual events for troubleshooting | Request ID, status, duration, safe error details |

- [ ] Review the existing Actuator health groups and `RequestCorrelationFilter`.
- [ ] Verify the compatible Spring Boot 4.2 dependencies for Micrometer Prometheus and Micrometer Tracing with the OpenTelemetry/OTLP exporter.
- [ ] Define the baseline authenticated expense-list and monthly summary workloads. Reuse the existing benchmark harness with a temporary database.
- [ ] Record environment, JVM and HikariCP pool settings, test dataset, measurement duration, and concurrency.

## 2. Metrics with Prometheus

- [ ] Add the Prometheus registry using Spring Boot's managed dependency versions.
- [ ] Add an opt-in observability configuration, with typed properties and editable settings in `.env.example`. Keep the existing production defaults limited to health monitoring.
- [ ] Expose `/actuator/prometheus` during the experiment on an internal management interface. Configure the management port, health-check routing, and scrape access together. Do not publish the metrics interface on the host by default.
- [ ] Add Prometheus to a dedicated observability Compose setup or optional Compose profile, with a configured scrape interval.
- [ ] Verify that Prometheus successfully scrapes metrics from the API.

| Metric | What to investigate |
| --- | --- |
| HTTP request rate | Throughput by HTTP method and route |
| HTTP request latency | p50, p95, and p99 using histogram buckets |
| HTTP 4xx and 5xx rates | Invalid requests versus server/dependency failures |
| HikariCP active, idle, and pending connections | Database pool saturation and waiting requests |
| JVM heap and garbage collection | Memory pressure |
| Process CPU | CPU bottlenecks |
| Health and readiness | Application state and database availability |

If the Redis caching extension is present, add cache hits, misses, and cache errors. If RabbitMQ notifications are present, add pending outbox events, publish failures, consumer retries, and dead letter counts.

Keep metric labels low-cardinality. Use route templates, status codes, operation names, and cache names. Exclude user IDs, expense IDs, raw query strings, and credentials.

**Completion criteria:** Prometheus can retrieve application metrics. The normal API configuration remains protected.

## 3. Grafana dashboards

- [ ] Add Grafana to the observability stack with Prometheus as its datasource.
- [ ] Create a provisioned dashboard for throughput, p95 latency, server errors, HikariCP active/pending connections, JVM memory, and CPU.
- [ ] Store the dashboard definition in the project for repeatable setup. Keep login credentials in ignored configuration.
- [ ] Verify dashboard panels reproduce the signals observed from the API and Prometheus.

Example PromQL queries (confirm the exported metric names):

```promql
sum(rate(http_server_requests_seconds_count[1m]))
```

```promql
histogram_quantile(
  0.95,
  sum by (le) (rate(http_server_requests_seconds_bucket[1m]))
)
```

```promql
sum(rate(http_server_requests_seconds_count{status=~"5.."}[1m]))
```

Enable the appropriate latency histograms for these percentile queries. Choose a scrape interval and rate window suitable for the load test.

## 4. Tracing with OpenTelemetry and Jaeger

- [ ] Configure Micrometer Tracing with an OpenTelemetry bridge and a compatible OTLP exporter.
- [ ] Add Jaeger to the optional observability stack and configure the OTLP endpoint through environment settings.
- [ ] Use framework instrumentation for HTTP server observations. Verify whether the supported JDBC instrumentation provides database spans; add targeted observations for the budget aggregate if needed.
- [ ] Capture a request trace from `GET /api/budgets/summary` and identify its root HTTP span and important child spans.
- [ ] Include trace ID and span ID in the structured request logs alongside the existing request ID. Verify filter ordering and MDC scoping so logs are correlated with the active trace.
- [ ] Configure a high sampling rate only for the controlled lab. Use a configurable, lower default for other environments.
- [ ] Verify that trace attributes and logs keep passwords, JWTs, sensitive financial data, and SQL bound parameter values private.

If notifications are implemented, optionally propagate trace context through RabbitMQ message headers and connect the producer and consumer observations.

```mermaid
flowchart LR
    A[Authenticated HTTP request] --> B[Spring Boot API]
    B --> C[(PostgreSQL)]
    B --> D[Actuator Prometheus metrics]
    D --> E[Prometheus]
    E --> F[Grafana]
    B --> G[Micrometer Tracing / OpenTelemetry]
    G --> H[Jaeger]
    B --> I[Structured correlated logs]
```

**Completion criteria:** A real request produces an exported trace and its trace identifier can be used to locate associated logs.

## 5. Load test and investigate a controlled failure

Use a uniquely named temporary Compose project and database volume to keep the experiment separate from the normal expense tracker database.

### Normal load

- [ ] Run authenticated requests with moderate and high concurrency using the existing [benchmark harness](../benchmarks/HttpLoadBenchmark.java).
- [ ] Capture throughput, p95 latency, errors, HikariCP active/pending connections, CPU, memory, and a few traces.
- [ ] Identify whether throughput plateaus or latency rises with concurrency, then compare the dashboard with the client benchmark.

### Deliberate database failure

- [ ] Start a sustained load test, then stop or temporarily disconnect PostgreSQL in the isolated stack.
- [ ] Observe readiness become unavailable while liveness remains healthy, where applicable.
- [ ] Inspect request failures, latency, HikariCP waiting connections, trace errors, and correlated logs.
- [ ] Record the time until the dependency recovers after PostgreSQL restarts, readiness returns to UP, and authenticated requests succeed again.
- [ ] Compare telemetry before, during, and after the failure. Distinguish observed evidence from hypotheses about the bottleneck.
- [ ] Remove the isolated stack after the investigation.

If Redis and RabbitMQ extensions are present, perform separate, controlled dependency failures for those services and compare their recovery behavior.

**Completion criteria:** The report explains how the incident appeared in metrics, traces, logs and readiness, and demonstrates successful recovery.

## 6. Verification and documentation

- [ ] Add integration tests for metrics exposure, production restrictions, representative metric data, trace/log correlation, and absence of credentials in telemetry.
- [ ] Verify the default application can start without the optional monitoring stack.
- [ ] Run `./mvnw verify` and verify the observability Compose stack.
- [ ] Create `docs/observability-notes.md` with dashboard screenshots, representative traces, load results, incident timeline, and reproduction commands.
- [ ] Update README and `todo.md`.

### Skills to explain

- Metrics, logs, and distributed tracing.
- Micrometer timers, counters, gauges, histogram buckets, and tags.
- Prometheus scraping and PromQL.
- Grafana dashboards and latency percentiles.
- OpenTelemetry trace IDs, span IDs, sampling, and context propagation.
- How to diagnose a saturated JDBC connection pool or an unavailable dependency.
- Why a service can remain live while becoming unready.
