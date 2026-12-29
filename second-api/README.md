# FlashDeal

Java 21 and Spring Boot 3 flash-sale API. See the [plan](docs/Plan.md), [implementation checklist](docs/todo.md), and [load baseline](docs/load-baseline.md).

## Local setup

Copy `.env.example` to `.env` and set `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`, `REDIS_PASSWORD`, and `JWT_SECRET`. Use unquoted `KEY=value` lines. `JWT_SECRET` must be base64 for at least 32 random bytes. For example, generate it in PowerShell with `[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))`.

From the project root, run `docker compose up -d mysql redis`, then `.\mvnw.cmd spring-boot:run` on Windows or `./mvnw spring-boot:run` elsewhere. Flyway creates the schema. The local profile seeds a demo buyer with username `demo` and password `flashdeal-demo`, plus one product. Fixtures run in the test profile as well. Provision production users and products before starting that profile. Hash provisioned passwords with the application's Argon2id encoder.

Fixture queries live in `src/main/resources/sql/fixtures/`. The reusable `SqlResourceLoader` reads files under `src/main/resources/sql/`, and `FixtureConfig` runs the fixture queries with prepared parameters when the `local` or `test` profile starts. Schema migrations live in `src/main/resources/db/migration/`.

`POST /api/auth/login` accepts `{"username":"demo","password":"flashdeal-demo"}` and returns a bearer token. `GET /api/products` and `GET /api/products/{id}` are public. Product detail uses the Bloom filter and Redis cache. `GET /api/orders/me` requires the bearer token and returns only that buyer's orders. Both list endpoints accept one-based `page` and `size` parameters. `POST /api/orders/seckill` accepts `{"productId":1}` with a bearer token and returns `201` when an order commits. It enforces a per-buyer rate limit, sale window, and one-order-per-product rule. Swagger UI is available under `/swagger-ui.html` in local and test profiles.

Run `.\mvnw.cmd test-compile`, `.\mvnw.cmd test`, and `.\mvnw.cmd verify` on Windows. The full stack uses `docker compose up --build -d --wait`. The API container uses the production profile and the `mysql` and `redis` service names.

`verify` runs Testcontainers integration and concurrency tests, including a 1,000-request HTTP load baseline. The latest raw metrics are written to `target/seckill-load-baseline.json`. A separate k6 script, [k6-seckill.js](scripts/k6-seckill.js), exercises the Compose API with 1,000 authenticated buyers. Its fixture requirements, results, and measurements are in [the baseline report](docs/load-baseline.md).

The root `.env` supplies local and Compose settings. Database and Redis host, port, and credentials, API port, JWT settings, rate-limit settings, and cache TTL settings are listed in `.env.example`. The production profile gets these through its environment. MySQL connections use UTC. Private environment files are excluded from Git and the Docker build context.
