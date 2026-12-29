# Spring Boot Scheduling Demo Plan

## Goal

Build a small Java 21 and Maven project that demonstrates Spring's `@Scheduled` and XXL-JOB by running the same demo job in two ways. Each execution logs a timestamp and an in-memory run count so you can see when it fires. See [GLOSSARY.md](GLOSSARY.md) for the project terms.

## Implementation

1. Create a single Spring Boot application with a shared demo job service.
2. Add a `@Scheduled` entry point. Run the job as soon as scheduling starts, then wait a configurable fixed delay after each execution finishes. Default to 10 seconds in `application.yml`.
3. Add an XXL-JOB executor and a named job handler that calls the same service. Run the Spring Boot app directly on Windows and use Docker Compose for XXL-JOB Admin and MySQL. Pin the Admin image, Java dependency, and database initialization script to the same XXL-JOB release. The executor reaches Admin through its published host port. The executor advertises its address using `host.docker.internal` so Admin can trigger it from the container.
4. Use `spring-scheduled` and `xxl-job` to select a scheduling mode. Default to Spring scheduling whenever neither mode profile is active, including when an unrelated profile such as `dev` is active. If both scheduling profiles are active, fail at startup with a clear message before either scheduler starts.
5. Document how to start each mode, register the executor and handler in XXL-JOB Admin, trigger the job manually, and configure a cron schedule.

## Verification

- Run `mvn test`.
- Start the app without a scheduling profile and confirm an immediate first execution followed by the configured delay. Verify that an unrelated profile also defaults to Spring scheduling.
- Activate both scheduling profiles and confirm startup fails with the expected message.
- Start XXL-JOB Admin and MySQL with Docker Compose, then start the app with the XXL-JOB profile. Trigger the job manually from the Admin UI and let it run once on a cron schedule. For each trigger, confirm a matching execution in the application logs and a successful result in Admin.

Implementation and verification are recorded in [todo.md](todo.md).
