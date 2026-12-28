# Expense Tracker API

Java 21, Spring Boot 4.2.1, PostgreSQL 17, Flyway and Spring Data JPA. The development API uses USD for all monetary amounts.

## Run locally

The project root contains an ignored `.env` file for local settings. If it is missing, copy `.env.example` to `.env` and fill in the required `DB_PASSWORD` and `JWT_SECRET` values. Use an unquoted `KEY=value` format compatible with Java properties and Docker Compose.

### VS Code with Bash (Git Bash on Windows)

Open the project root in VS Code, then select **Terminal → New Terminal**. Use the terminal profile dropdown to select **Git Bash**.

Start PostgreSQL and then Spring Boot in the terminal:

```bash
docker compose up -d postgres
./mvnw spring-boot:run
```

If the Maven Wrapper script is not executable, run `bash ./mvnw spring-boot:run` instead. Press **Ctrl+C** to stop the API.

### PowerShell

Start PostgreSQL and Spring Boot from the project root:

```powershell
docker compose up -d postgres
.\mvnw.cmd spring-boot:run
```

Spring Boot defaults to the `local` profile for workstation development. Its configuration imports the file through `spring.config.import: "optional:file:./.env[.properties]"`. Docker Compose also reads the same file and passes the relevant settings to its containers. Existing process environment variables take precedence over the file. Changes to `.env` take effect when the application restarts.

The API listens on `127.0.0.1:8080` by default. Set `JWT_SECRET` to a base64-encoded random value of at least 32 decoded bytes. Keep the same secret across restarts if existing tokens should stay valid. Generating a fresh secret invalidates prior tokens. Access tokens expire after 15 minutes by default. Flyway applies pending versioned migrations during startup and Hibernate validates the mapped schema.

The database password in the file must match the PostgreSQL account. If a named volume already exists, editing `DB_PASSWORD` does not change the password inside that database. Keep its existing password or rotate it in PostgreSQL before updating the file.

With the local profile, open [the application home page](http://localhost:8080/) to be redirected to Swagger UI. You can also open [Swagger UI directly](http://127.0.0.1:8080/swagger-ui/index.html) or [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs). Use the Authorize button to supply the access token from login for protected operations.

### Authenticate in Swagger UI

1. Open [Swagger UI](http://localhost:8080/).
2. Execute `POST /api/auth/register` with your email, password, and full name to create an account.
3. Execute `POST /api/auth/login` with the registered email and password.
4. Copy the returned `accessToken`, click **Authorize**, and paste it into the `bearerAuth` field.
5. Execute protected endpoints such as `GET /api/categories`. Swagger adds the Bearer prefix automatically.

Other HTTP clients, including those calling the production API, send the token in this header:

```http
Authorization: Bearer <accessToken>
```

Registration normalizes the email, requires a unique address and a password of 12 to 256 characters (measured in Java UTF-16 code units), and returns the user ID, email, and name. Passwords are hashed with Argon2id using 19 MiB of memory, two iterations, and parallelism one. Existing BCrypt hashes are recognized and upgraded to Argon2id after successful login; the 72-byte BCrypt limit applies only to verifying those legacy passwords.

Login returns a bearer access token and its expiry duration. Only the two authentication POST endpoints are public. The remaining API requires the bearer header. Authentication failures return `401`. Data created under the former local development identity remains assigned to its original account, which has no usable password.

| Method | Path |
|---|---|
| POST | `/api/auth/register` |
| POST | `/api/auth/login` |
| GET | `/api/categories` |
| POST | `/api/categories` |
| DELETE | `/api/categories/{id}` |
| GET, POST | `/api/expenses` |
| GET, PUT, DELETE | `/api/expenses/{id}` |
| PUT | `/api/budgets/{month}/{categoryId}` |
| GET | `/api/budgets/summary?month=YYYY-MM` |
| GET | `/api/reports/expense-breakdown?month=YYYY-MM` |
| GET | `/api/exchange-rates?base=USD&target=EUR` |
| GET | `/api/notifications?page=0&size=20` |
| PATCH | `/api/notifications/{id}/read` |

Category request example: `{"name":"Food"}`. Expense request example: `{"amount":12.40,"description":"Lunch","expenseDate":"2026-12-22","categoryId":1}`. An expense `PUT` replaces all four fields and requires each one. A category in use returns HTTP `409`. Missing resources return `404`.

### Expense list

`GET /api/expenses?categoryId=1&startDate=2026-12-01&endDate=2026-12-31&page=0&size=20` returns a JSON page with `content`, `page`, `size`, `totalElements`, and `totalPages`. Filters are optional, and both supplied dates are inclusive. Page numbers start at zero. Default size is 20 and maximum size is 100. Results sort by expense date descending, then ID descending. A valid category ID belonging to no accessible category returns `404`.

### Budgets and reports

`PUT /api/budgets/2026-12/1` accepts `{"limitAmount":100.00}`. It returns `201` for the initial creation and `200` for replacement with the existing budget ID. A month must contain a four-digit positive year and a valid two-digit month.

The monthly summary returns `month` and a `categories` array containing each owned category, its spending, budget limit, and remaining amount. Spending includes expenses from the first day of the month up to the first day of the next month. Categories without spending report zero. Categories without a budget return null for limit and remaining amount. Negative remaining amounts indicate overspending.

The budget summary cache is disabled by default. To enable it for a local run, start Redis with `docker compose --profile cache up -d redis`, set `CACHE_ENABLED=true` in `.env`, and restart the API. `REDIS_HOST` and `REDIS_PORT` select the Redis server, and `CACHE_TTL` defaults to `5m`. The API container uses the Compose service name `redis`. When Redis is temporarily unavailable, summary requests calculate from PostgreSQL. The cache stores a JSON summary under the authenticated user's ID, month, and database revision. Expense, category, and budget writes increment the owner's revision in the same transaction. Old entries expire after the TTL. Redis is optional for readiness because the API can calculate summaries from PostgreSQL.

The expense breakdown report uses `JdbcClient` to return `month`, `total`, and a `categories` array with `categoryId`, `categoryName`, and `amount`. It includes categories with expenses during the month, ordered by category ID. An empty month returns a zero total and an empty array. The SQL uses the authenticated user's ID and the same month boundaries as the budget summary.

### Currency exchange rates

`GET /api/exchange-rates?base=USD&target=EUR` uses Spring `RestClient` to fetch the latest available rate from [Frankfurter](https://frankfurter.dev/) and returns `base`, `target`, `date`, and `rate`. This is a read-only learning example. It does not convert or change stored expense amounts, which remain in USD. An invalid currency pair returns `400`; an unavailable or malformed provider response returns `502`. The endpoint requires the usual bearer token. The service test uses a mock HTTP server and does not need internet access.

### Budget alerts

An alert is created when a category's spending for a month reaches at least 90% of its budget. For example, spending of 90.00 against a 100.00 limit qualifies, while 89.99 does not. Creating or lowering a budget can also trigger an alert. Each user, category, and month has at most one alert. The alert records the category name, spending, limit, month, and creation time as a historical snapshot. Later spending decreases do not remove it.

`GET /api/notifications` returns only the authenticated user's alerts, newest first. It uses the same `page` and `size` rules as the expense list. `PATCH /api/notifications/{id}/read` returns `204` and can be repeated. Another user's ID returns `404`. These endpoints are available in Swagger UI.

By default, `NOTIFICATION_TRANSPORT=local` delivers a Spring event after the expense or budget transaction commits. To use RabbitMQ, set `NOTIFICATION_TRANSPORT=rabbit`, set a nonempty `RABBITMQ_PASSWORD` in `.env`, run `docker compose --profile notifications up -d rabbitmq`, and restart the API. The root `.env` supplies `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, and `RABBITMQ_PASSWORD` for a local Java run. The API container uses the Compose hostname `rabbitmq`. For the full container stack, run `docker compose --profile notifications up --build -d --wait` with the same `.env`.

In RabbitMQ mode, qualifying writes commit an outbox event in PostgreSQL. A publisher polls pending events, waits for broker confirmation, and retries temporary failures with increasing delays. `NOTIFICATION_POLL_DELAY` defaults to `2s`. The consumer creates the notification idempotently. `NOTIFICATION_RETRY_ATTEMPTS` defaults to `3` and `NOTIFICATION_RETRY_DELAY` to `500ms`. After those attempts fail, RabbitMQ routes the message to `budget.alert.dead`. The management UI is available at `http://localhost:15672` by default when the optional broker is running. Notifications stay in PostgreSQL and are visible through the API. See [notifications notes](docs/notifications-notes.md) for delivery behavior and limitations.

Application errors use JSON Problem Details. Invalid request fields include an `errors` array with field and message entries.

## Runtime profiles and configuration

| Profile | Purpose | API documentation |
| --- | --- | --- |
| `local` | Local development with loopback binding and JSON logs | Enabled |
| `test` | Testcontainers and operational integration tests | Enabled |
| `production` | Container runtime with JSON logs and graceful shutdown | Disabled |

The default local profile enables documentation and binds to loopback. Compose explicitly uses the production profile and binds the container port to loopback on the host. Only the local profile imports `.env` directly; the test and production profiles use their own configuration and environment.

| Environment variable | Description |
| --- | --- |
| `DB_HOST` | PostgreSQL host, default `localhost` |
| `DB_PORT` | PostgreSQL port, default `5433` (`5432` inside Compose) |
| `DB_NAME` | Database name, default `expense_tracker` |
| `DB_USER` | Database user, default `expense_tracker` |
| `DB_PASSWORD` | Required database password |
| `JWT_SECRET` | Required base64-encoded signing secret |
| `JWT_ISSUER` | JWT issuer, default `expense-tracker` |
| `JWT_AUDIENCE` | Intended API audience, default `expense-tracker-api` |
| `JWT_LIFETIME` | Access token lifetime, default `15m` (1 second to 1 hour) |
| `API_PORT` | Local API port or host port in Compose, default `8080` |
| `EXCHANGE_RATE_BASE_URL` | Frankfurter API base URL, default `https://api.frankfurter.dev/v1` |
| `EXCHANGE_RATE_TIMEOUT` | Connect and read timeout for rate requests, default `3s` |
| `VIRTUAL_THREADS_ENABLED` | Use Java 21 virtual threads for supported Spring Boot executors and Tomcat requests, default `false` |
| `SPRING_PROFILES_ACTIVE` | Optional process environment override for the runtime profile |

Health checks are public and return status only. Use `/actuator/health`, `/actuator/health/liveness` and `/actuator/health/readiness`. Readiness includes PostgreSQL connectivity. Requests return an `X-Request-Id` response header and generate structured logs with the request ID, HTTP status, and duration.

## Run the full Docker stack

From the project root with `.env` configured:

**Bash**

```bash
docker compose up --build -d --wait
docker compose ps
curl -fsS http://localhost:8080/actuator/health/readiness
docker compose down
```

**PowerShell**

```powershell
docker compose up --build -d --wait
docker compose ps
Invoke-RestMethod 'http://127.0.0.1:8080/actuator/health/readiness'
docker compose down
```

Docker builds the executable JAR in a Java 21 builder stage and runs it from a Java 21 runtime image as a non-root user. The API waits for PostgreSQL to be healthy, then initializes Flyway and Hibernate. Docker Compose preserves the named database volume when the stack is shut down.

If Docker Hub is temporarily unreachable, the Dockerfile accepts `JAVA_BUILD_IMAGE` and `JAVA_RUNTIME_IMAGE` build arguments to use a trusted mirror of the same Java images.

## Tests and CI

Run from the project root. Docker must be running for the Testcontainers integration tests.

**Bash**

```bash
./mvnw test
./mvnw verify
```

**PowerShell**

```powershell
.\mvnw.cmd test
.\mvnw.cmd verify
```

The GitHub Actions workflow builds and verifies the application with Java 21 and then builds the Docker image. See [the CI workflow](.github/workflows/ci.yml).

## Virtual threads experiment

Set `VIRTUAL_THREADS_ENABLED=true` in the local `.env` and restart the API to enable Java 21 virtual threads. The default is `false`, which performed better in this project's measured expense-list workload. Docker Compose uses the same setting after rebuilding the current source and recreating the API container. See [the benchmark guide and results](docs/virtual-threads-benchmark.md) for the reproducible comparison using a temporary database.

See [the TODO](docs/todo.md) for the remaining stages.
