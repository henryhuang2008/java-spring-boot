# Stage 0 — Java and Spring Foundations

Follow [the implementation checklist](todo.md) while working through this exercise. This file records the environment check and gives you a small program to inspect before building the Spring Boot project.

## Environment check

| Tool | Observed state | Next action |
| --- | --- | --- |
| Java 21 | Eclipse Temurin 21.0.13.1 is installed. After restarting Codex, `java` and `javac` both resolve from `PATH` and report version 21.0.13.1. | Complete the Java practice and explanation questions below. |
| Maven | Apache Maven 3.9.16 is installed under the user programs directory. Its `bin` folder was added to the user `PATH`; `mvn.cmd -version` reports Java 21.0.13.1. | Open a fresh terminal and confirm `mvn -version` resolves normally. The project will also include Maven Wrapper. |
| Docker | Docker CLI and Linux engine both report 29.0.1. | Ready for the project database container. |
| PostgreSQL 17 | The local `postgres:17` image runs PostgreSQL 17.12. A local `psql` command is not installed, but the Docker image supplies PostgreSQL tools. | Use `postgres:17` in the project Docker Compose file. |

These checks were made on 2026-12-22. The Java exercise ran successfully with the installed JDK, and the Java, Docker, and PostgreSQL setup check is complete.

## Java exercise

Read [JavaFoundations.java](../exercises/stage0/JavaFoundations.java), predict its output, then run it from a fresh terminal:

```powershell
java exercises/stage0/JavaFoundations.java
```

The program covers records, constructor validation, generics, collections, `Optional`, streams, `BigDecimal`, `LocalDate`, `YearMonth`, `Instant`, exceptions, and pattern matching. Change one December amount and confirm the assertion catches an incorrect expected total. Add a fourth expense in January and verify the December total stays the same.

## Explain before moving on

1. Why is `new BigDecimal("12.40")` preferable to `new BigDecimal(12.40)` for money?
2. Why does the expense date use `LocalDate`, while an account creation timestamp should use an instant in UTC?
3. What does `Optional` force the caller to consider in `findById`?
4. What happens if an `Expense` has an empty category or a nonpositive amount?
5. Why does `compareTo` express the monetary assertion more clearly than `equals` here?

## Spring sample

The [disposable sample](../exercises/stage0/spring-sample/pom.xml) uses Spring Boot 4.2.1, Spring Security managed by Boot, Testcontainers 2.0.5, and `springdoc-openapi` 3.3.0. It compiled and packaged on Java 21. When run, `GET /hello` returned `{"message":"Hello from a constructor-injected service"}` and `GET /v3/api-docs` returned `200`. This verifies the selected dependencies for the sample; the expense tracker must verify its full dependency set in Stage 1.

Open the sample classes in this order: `DemoApplication`, `GreetingProperties`, `GreetingService`, `GreetingController`, then `SampleSecurity`. Trace how component scanning registers the service and controller, configuration properties bind `demo.message`, and constructor injection supplies each dependency. The security configuration permits requests only for this disposable exercise.

To run the sample from its directory, use `mvn spring-boot:run`, then request `http://localhost:18080/hello`. Maven needed the Windows system proxy to download dependencies in this environment; the first build was run with a temporary Maven proxy settings file. The already built JAR can also run with `java -jar target/stage0-spring-sample-0.0.1-SNAPSHOT.jar`.

Explain how `@Transactional` uses a Spring proxy and why a method calling another method on the same object bypasses that proxy. Verify transaction behavior in the project during Stage 1.

Do not mark Stage 0 complete until the setup checks pass, the Java program runs, and you can answer the questions above without reading the source.
