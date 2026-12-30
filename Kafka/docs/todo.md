# Implementation checklist

- [x] Separate API and background consumer projects with no shared code module.
- [x] API validates orders and confirms Kafka publication before returning 202.
- [x] Consumer runs without an HTTP server.
- [x] Preserve transactional duplicate protection, write budget, retries, and DLT handoff.
- [x] Keep compatible message JSON and Kafka type headers in both projects.
- [ ] Measure production PostgreSQL capacity, Kafka storage, retention, and backlog drain time.
- [ ] Configure external lag/disk monitoring and traffic controls for production.

The earlier operator endpoints, automatic admission checks, HTTP metrics, and HTTP replay were removed as part of the requested simplification. Historical stage results remain in verification.md.
