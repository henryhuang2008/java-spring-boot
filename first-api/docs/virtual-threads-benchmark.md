# Java 21 virtual threads benchmark

## Question

Does enabling Spring Boot virtual threads improve this expense tracker's throughput or HTTP latency when multiple clients request a page of expenses at the same time?

## Test design

The benchmark uses the actual authenticated `GET /api/expenses?page=0&size=20` endpoint with JWT verification, owner lookup, filtered/ordered JPA queries, database pagination, DTO mapping, JSON serialization, and structured request logging.

| Setting | Value |
| --- | --- |
| Server | Spring Boot 4.2.1, embedded Tomcat, Java 21.0.13.1 |
| Database | Disposable PostgreSQL 17 database in Docker |
| Dataset | One authenticated user, eight categories, 5,000 expenses |
| Server JVM heap | 512 MiB initial and maximum |
| Database connection pool | 10 connections |
| Platform thread limit | 200 Tomcat worker threads |
| Client | Java 21 HTTP/1.1 with connection reuse and virtual client workers in both modes |
| Concurrency | 16 and 256 simultaneous client workers |
| Warm-up per scenario | 8 seconds |
| Measurement per scenario | 12 seconds plus completion of requests already in flight |
| Execution order | Platform, virtual, virtual, platform |
| Logging | Application's normal structured request logging in both modes |

Each client worker issues a request, waits for its response, and immediately issues another until the measurement interval ends. This is a closed-loop load test. The load generator counts successful HTTP 200 responses, errors, and elapsed wall time. Response latency is measured on the client from sending a request through receiving its response.

- Throughput is successful requests divided by elapsed seconds.
- p50 is the median request latency.
- p95 and p99 record tail latency. For example, p95 is the time within which 95% of successful responses complete.

The benchmark runs both the server and load generator on the same Windows host, so their CPU usage and any background activity can influence measurements. PostgreSQL storage and JDBC connection capacity also influence the results.

The measurement on December 22, 2026 used an AMD Ryzen 7 PRO 5850U with 16 logical processors. Docker Desktop reported 16 CPUs and about 7.2 GiB of available memory. PostgreSQL was the local 17.12 image. The server running on Windows, the client JVM, and the Docker database shared the host. The benchmark used a fresh temporary database; the existing expense tracker database stayed separate.

## Results

The Spring Boot setting was `VIRTUAL_THREADS_ENABLED=false` for round 1 and 4, and `true` for round 2 and 3. The application request logs confirmed that the two configurations used different request workers: `http-nio-127.0.0.1-18086-exec-*` for platform threads and `tomcat-handler-*` for virtual threads.

| Concurrency | Server mode | Throughput (req/s) | p50 (ms) | p95 (ms) | p99 (ms) | HTTP errors |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 16 | Platform | 297.31 | 46.51 | 98.72 | 157.93 | 0 |
| 16 | Virtual | 208.16 | 66.91 | 152.78 | 227.50 | 0 |
| 256 | Platform | 326.45 | 705.42 | 1289.30 | 1699.96 | 0 |
| 256 | Virtual | 303.36 | 823.19 | 1365.72 | 1755.78 | 0 |

Throughput is calculated from the combined successful request count and elapsed measurement time for the two repetitions. The latency columns are arithmetic means of the two per-run percentiles, not percentiles of pooled request samples. All eight measured scenarios completed with zero errors and a total of 28,205 successful requests.

| Concurrency | Throughput change with virtual threads | p95 latency change |
| ---: | ---: | ---: |
| 16 | −30.0% | +54.8% |
| 256 | −7.1% | +5.9% |

The individual runs show the variation hidden by the combined statistics:

| Round | Server mode | Concurrency | Throughput (req/s) | p95 (ms) |
| ---: | --- | ---: | ---: | ---: |
| 1 | Platform | 16 | 305.41 | 91.54 |
| 2 | Virtual | 16 | 230.05 | 130.94 |
| 3 | Virtual | 16 | 186.39 | 174.62 |
| 4 | Platform | 16 | 289.22 | 105.91 |
| 1 | Platform | 256 | 342.01 | 1285.23 |
| 2 | Virtual | 256 | 258.13 | 1479.31 |
| 3 | Virtual | 256 | 350.52 | 1252.13 |
| 4 | Platform | 256 | 311.31 | 1293.38 |

Read the [raw benchmark CSV](../benchmarks/results/virtual-threads-20261222-115202.csv) for each run's elapsed time, successful requests, and all recorded percentiles.

## Interpretation

At 16 concurrent clients, the platform-thread configuration performed better in both repetitions. The platform pool can already accommodate this level of concurrency, so making each request use a virtual thread offers little opportunity to improve capacity. The higher p95 latency and lower throughput suggest additional overhead on this particular workload.

At 256 concurrent clients, increasing the concurrency from 16 produced relatively little additional throughput while latency rose sharply in both modes. The server performs blocking JDBC queries through a ten-connection HikariCP pool. Virtual threads allow more concurrent requests to wait cheaply, but waiting requests still compete for those same database connections.

Other costs, such as JWT validation, SQL execution, mapping and serializing responses, writing logs, and client/server scheduling on a shared host, can also limit throughput. The virtual-thread high-concurrency runs ranged from 258.13 to 350.52 requests per second, overlapping the platform runs' 311.31–342.01 range. The difference at high concurrency is therefore inconclusive as a general performance advantage. The benchmark did not include database wait metrics or CPU profiles, so it cannot establish the precise cause of the overhead or quantify thread pinning.

**Recommendation:** Keep `VIRTUAL_THREADS_ENABLED=false` as the default for this measured workload. The opt-in switch remains available for later experiments, particularly workloads with substantially more blocking I/O or different connection pool constraints. Use longer tests and multiple hosts or client machines before drawing conclusions about production capacity.

All 22 regression tests passed with the new configuration switch. The temporary benchmark database, volume, and four application processes were removed after the measurements.

## Why virtual threads might help

Platform threads are backed by operating-system threads. A platform thread occupied by a request that waits for JDBC or database I/O remains unavailable to other requests during that wait. Virtual threads are scheduled by the JVM over a smaller set of carrier platform threads. During supported blocking operations the JVM can suspend the virtual thread and use its carrier to run other work.

```mermaid
flowchart LR
    subgraph Platform
        A[HTTP request] --> B["OS worker thread"]
        B --> C["Wait for JDBC connection or query"]
    end
    subgraph Virtual
        D[HTTP request] --> E["Virtual thread"]
        E --> F["Suspend during supported blocking"]
        F --> G["Carrier can run another request"]
    end
```

Using virtual threads does not increase the available CPU cores, the pool of ten JDBC connections, or the database's query capacity. The benchmark measures how these limits affect the request workload at different concurrency levels.

## Reproduce locally

First package the application using the Maven Wrapper, then run the benchmark script. It creates its own database and removes the temporary benchmark containers afterward. It does not use your regular expense tracker data.

```powershell
.\mvnw.cmd package -DskipTests
.\benchmarks\virtual-threads.ps1
```

From Git Bash in VS Code, invoke the PowerShell benchmark script through a separate process:

```bash
./mvnw package -DskipTests
pwsh -NoProfile -File benchmarks/virtual-threads.ps1
```

The script writes raw measurements to a timestamped CSV under `benchmarks/results/`. Set `VIRTUAL_THREADS_ENABLED=true` in the project's ignored `.env` and restart the application to opt in for local development. The Docker Compose API service uses the same setting.
