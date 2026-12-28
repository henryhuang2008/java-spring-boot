# Budget database writes across replicas

Set a fleet-wide budget for attempted write transactions per second and concurrent database connections. All consumers count toward that budget, including consumers processing retries and replayed submissions. Derive each instance's limits from the fleet budget and the maximum replica count so scaling the service stays within the database's allocated capacity.

## Consequences

- Consumers check permits immediately. When capacity is exhausted, records stay on their current topics and consumers continue polling while consumption is paused.
- The initial load test uses a fleet-wide target of 50 attempted write transactions per second. Production rate and connection limits come from measured database capacity.
- The operator endpoint updates a centrally persisted desired budget. Replicas apply it locally and report their applied values so operators can verify a change across the fleet.
- Replicas need a fresh budget before starting database work. When a replica cannot refresh its budget for 30 seconds, it pauses new writes while continuing to poll. It resumes processing when it receives a fresh positive budget.
- A zero budget is a deliberate maintenance pause. In-flight transactions finish and new attempts wait. The API can continue accepting submissions within the Kafka admission limits.
