# Stage 4 — Documentation, operations, and release readiness

## Release verification results

The Maven Wrapper `clean verify` build passed with seven isolated service unit tests and fifteen PostgreSQL 17.12 integration tests. The operational tests checked all twelve documented API operations, request and response examples, bearer security declarations, public health probes, production documentation restrictions, and request correlation logs.

Additional checks against running applications:

| Check | Result |
| --- | --- |
| Local Swagger UI HTML and JavaScript | HTTP 200 for both resources |
| Live Swagger configuration and OpenAPI JSON | Correct API document URL, eight resource paths, bearer scheme |
| Multi-stage Docker build | Java 21 application image built successfully from source |
| Compose startup with a fresh PostgreSQL volume | PostgreSQL and the API became healthy; Flyway applied V1 |
| Authenticated HTTP smoke test | Registered and logged in, created a category, expense of $12.40 and budget of $20.00; report showed $7.60 remaining |
| Production security | Anonymous request returned 401; authenticated OpenAPI request returned 404 |
| Runtime container user | UID 10001 |
| Shutdown | Tomcat reported graceful shutdown complete |

Docker Hub downloads failed locally, so the verification build used official Eclipse Temurin Java 21 images from Amazon ECR Public and Google's Docker Hub mirror. A temporary Maven proxy configuration was provided as a BuildKit secret. No proxy setting was embedded in the runtime image. The built image is tagged `expense-tracker:local`. All temporary application containers, PostgreSQL volumes and test containers were removed after verification.

This workspace has no Git repository, so the release smoke test used a clean Docker source build and a newly created isolated database. The GitHub Actions workflow is configured and its two project commands succeeded locally. A remote CI run has not been triggered.

## Unit tests and integration tests

A unit test isolates business logic and executes without a Spring application context or database. `CategoryServiceTest` mocks the repository to test the duplicate-category rule. `BudgetServiceTest` uses mocked aggregate results to verify calculations and December-to-January boundaries. `ExpenseServiceTest` checks filter and ownership rules, while `AuthServiceTest` verifies that rejected authentication cannot issue a token and duplicated emails cannot create another account. The project uses JUnit Jupiter 6.1.3, managed by Spring Boot 4.2.1.

Integration tests start the Spring application context, use MockMvc to exercise HTTP controllers and Spring Security, and run SQL against PostgreSQL through Testcontainers. They verify the behavior of the assembled application including Flyway migrations. Maven Surefire runs unit tests in `test`; Maven Failsafe runs integration tests during `verify`.

## OpenAPI and Swagger UI

OpenAPI documents the API contract in machine-readable JSON. Swagger UI renders it and provides interactive requests. We configure a bearer JWT security scheme, document public and protected operations, and include DTO examples and response status definitions. The local and test profiles enable it; production disables it.

The application home page (`/`) redirects to `/swagger-ui/index.html` in the local and test profiles. The OpenAPI JSON is available at `/v3/api-docs`. The Auth endpoints allow users to obtain a token, and the remaining API operations document the required bearer.

Read [OpenApiConfig.java](../src/main/java/com/example/expensetracker/config/OpenApiConfig.java) and the controller and DTO classes.

## Configuration profiles

Spring Boot loads common settings from `application.yml`, then overrides values from the active profile. Environment variables supply secrets and deployment-specific settings.

| Profile | Intended use | Key differences |
| --- | --- | --- |
| local | Development on the workstation | Loopback binding, documentation enabled, JSON logs |
| test | Automated tests | Test-generated credentials, Testcontainers, documentation enabled |
| production | Container or service | All-interface container binding, documentation disabled, JSON logs |

`JwtProperties` and `ApiDocumentationProperties` bind typed application configuration. The same application JAR is used across profiles.

### Native config import for local secrets and settings

Spring Boot defaults to the local profile. `application-local.yml` imports the root environment file as a Java properties document:

```yaml
spring:
  config:
    import: "optional:file:./.env[.properties]"
```

The `[.properties]` suffix is an extension hint for an otherwise unrecognized file extension. The relative file path is resolved against the working directory, so launch the application from the project root. `optional:` allows the file to be absent when values are supplied through the environment instead.

The ignored `.env` contains local settings as unquoted `KEY=value` entries. Its database and JWT settings resolve the placeholders in `application.yml`. Compose automatically reads the same file for interpolation, then injects the selected values into the production container. Real process environment variables override values imported from the file. The test and production profiles do not directly load the local environment file, keeping local edits and secrets out of those runtimes. Restart the application or recreate the Compose services to apply changes.

Use [the environment template](../.env.example) for the supported settings. Keep the populated `.env` out of Git and Docker build contexts.

Verification used a temporary `.env` with custom HTTP and database ports, generated database and signing credentials, and a seven-minute token lifetime. The packaged application started with the default local profile and no corresponding process environment variables, connected to PostgreSQL, registered and authenticated a user, and returned a 420-second token lifetime. The rebuilt Compose stack independently used a temporary environment file with a nine-minute lifetime and returned a 540-second token. All 22 regression tests passed with the test and production profiles.

## Actuator health and readiness

Liveness answers whether the application process can still operate. Readiness answers whether it should receive requests. Our liveness group checks Spring's application state; the readiness group also checks the database. That permits a temporary database outage to make the application unready while the process stays alive.

```mermaid
flowchart LR
    A["App starts"] --> B["Flyway migrations"]
    B --> C["Hibernate validation"]
    C --> D["Application ready"]
    D --> E["Readiness checks database"]
    E -->|UP| F["Accept traffic"]
    E -->|DOWN| G["Remove from ready traffic"]
```

Only the health Actuator endpoint is exposed, and its details are hidden. Spring Security allows unauthenticated health checks. Other Actuator endpoints are not exposed.

## Structured logs and request correlation

`RequestCorrelationFilter` runs before Spring Security and generates a UUID for each HTTP request. It places the ID in the logging MDC and returns it as the `X-Request-Id` response header. The request completion log also includes status and duration. The filter does not log request bodies, bearer tokens, cookies, URLs, or request parameters.

`RequestCorrelationFilter` uses Lombok `@Slf4j`. At compile time, Lombok generates the `log` field used by `log.atInfo()`. The logs still use SLF4J and Spring Boot's configured logging backend; the annotation only removes the handwritten logger declaration.

An example log structure in the production profile:

```json
{
  "message": "HTTP request completed",
  "requestId": "example-generated-uuid",
  "status": 200,
  "durationMs": 9
}
```

Read [RequestCorrelationFilter.java](../src/main/java/com/example/expensetracker/config/RequestCorrelationFilter.java).

## Docker and graceful shutdown

The Dockerfile uses a Java 21 JDK image to compile and package the application. A second stage copies the executable JAR into a Java 21 runtime image and runs it as a non-root user. The JVM runs as the container's main process so it can receive shutdown signals directly.

Compose runs the API and PostgreSQL together and waits for the database health check before starting the API. Spring uses Flyway to migrate the database on startup and Hibernate to validate mappings. The container health check calls the Actuator readiness endpoint.

On shutdown, Spring stops accepting new requests and gives active requests time to finish before exiting. Compose allows 30 seconds for graceful shutdown while Spring's shutdown-phase timeout is 20 seconds.

Read [Dockerfile](../Dockerfile) and [docker-compose.yml](../docker-compose.yml).

## CI

The GitHub Actions workflow checks out code, sets up Java 21, runs Maven Wrapper verification (including the PostgreSQL integration tests), then builds the Docker image. CI provides the same test gate for proposed changes and automatically packages the application only after verification succeeds.

Read [ci.yml](../.github/workflows/ci.yml).
