# Spring Boot Scheduling Demo

This Java 21 Maven application runs one demo job through Spring scheduling or XXL-JOB. Every execution logs the mode, timestamp, and an in-memory count. It uses Spring Boot 3.5.16 and XXL-JOB 3.2.0.

## Spring scheduling

Run `mvn spring-boot:run`. The first execution starts immediately. Later executions start 10 seconds after the preceding execution finishes. Set `DEMO_FIXED_DELAY` to a Spring duration such as `2s` to change the interval. Spring scheduling also runs with an unrelated profile such as `dev`. Use the `spring-scheduled` profile to select it explicitly.

## XXL-JOB

1. Start Docker Desktop with Linux containers and run `docker compose up -d` from this directory.
2. Open [XXL-JOB Admin](http://localhost:18080/xxl-job-admin) and sign in with the upstream demo credentials `admin` and `123456`.
3. In Executor Management, add an executor with app name `scheduling-demo` and automatic registration.
4. Run `mvn spring-boot:run '-Dspring-boot.run.profiles=xxl-job'` on Windows. The executor registers itself with Admin at `http://127.0.0.1:18080/xxl-job-admin` and advertises `http://host.docker.internal:19999/` for calls from the Admin container. Registration can take up to a minute.
5. In Task Management, add a task for `scheduling-demo`. Select CRON with `0/10 * * * * ?`, BEAN running mode, `demoJobHandler` as the handler, First routing, and Serial execution blocking.
6. Use Run once to trigger manually. Confirm `mode=xxl-job` in the application log and a successful result in Admin. Start the task and confirm another successful execution from the cron schedule. Stop the task when finished.

If changing `XXL_JOB_ACCESS_TOKEN`, give Compose and the application the same value. `XXL_JOB_ADMIN_ADDRESS`, `XXL_JOB_EXECUTOR_ADDRESS`, and `XXL_JOB_EXECUTOR_PORT` can override the application endpoints. The executor port and Compose port mapping must agree with the advertised address.

To stop, press Ctrl+C in the app terminal and run `docker compose down`. The named MySQL volume retains Admin settings. This setup uses local demo credentials.

## Verification

Run `mvn test`. Activating `spring-scheduled` and `xxl-job` together should fail startup with a clear error.

The bundled MySQL initialization script is from the pinned XXL-JOB release and carries its GPLv3 license. [Schema source](https://github.com/xuxueli/xxl-job/blob/3.2.0/doc/db/tables_xxl_job.sql)
