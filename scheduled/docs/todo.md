# Spring Boot Scheduling Demo To-Do

This checklist follows the [reviewed plan](plan.md).

## Build the demo

- [x] Set up a Java 21 Maven project with Spring Boot and a shared demo job that logs a timestamp and an in-memory run count.
- [x] Add the Spring `@Scheduled` entry point with an immediate first execution and a configurable fixed delay that defaults to 10 seconds.
- [x] Add the XXL-JOB executor and named job handler. Use the same XXL-JOB release for the Java dependency, Admin image, and database initialization script.
- [x] Configure Docker Compose for Admin and MySQL. Run the app on Windows, connect it to Admin through the published host port, and advertise the executor via `host.docker.internal`.
- [x] Add the `spring-scheduled` and `xxl-job` profiles. Default to Spring scheduling when neither mode is selected, and fail startup if both are active.
- [x] Document how to run each mode, register the executor and handler, and trigger the job manually or on a cron schedule.

## Verify the demo

- [x] Run `mvn test`.
- [x] Verify the immediate first Spring execution and the configured delay. Confirm the unrelated `dev` profile through the profile test.
- [x] Activate both scheduling profiles and confirm startup fails with a clear message.
- [x] Trigger one manual and one cron execution from XXL-JOB Admin. Confirm matching application log entries and successful trigger and handler codes in Admin for each.
