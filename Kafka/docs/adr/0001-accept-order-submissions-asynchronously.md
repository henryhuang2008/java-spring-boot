# Accept order submissions asynchronously

The API returns `202 Accepted` after Kafka confirms publication of an Order Submission. Processing is at least once, and a consumed offset advances only after the database transaction commits or Kafka confirms publication to a retry topic or the dead-letter topic. This lets the API acknowledge queued work during traffic spikes while consumers process orders within database capacity.

## Consequences

- The initial contract supports a single create operation per order ID. Later submissions can overtake failed submissions in retry topics, so an order lifecycle with dependent operations would require a fresh ordering decision.
- Client retries, Kafka redelivery, and dead-letter replay preserve the client-supplied order ID and order details. PostgreSQL enforces uniqueness of the order ID. The first transaction to commit establishes the order details. A subsequent match is a duplicate and succeeds without creating another order. A subsequent mismatch is a permanent Order Submission Conflict.
- Production uses three replicas per primary, retry, and dead-letter topic, requires at least two in-sync replicas, and publishes with `acks=all`. This supports acceptance through one broker outage while two replicas remain in sync.
- Size primary and retry retention for the planned peak backlog, outage, and drain time. Alert on oldest unprocessed record age and broker disk headroom. Temporarily reject new submissions at the admission threshold to protect accepted work.
- The automatic recovery window lasts one hour from the first retryable database failure. A permanent failure goes to the dead-letter topic immediately. A retryable database failure goes there only after a database attempt fails at or beyond the recovery deadline. Waiting for capacity leaves the failure attempt count unchanged.
- The first retry delays are 2, 4, and 8 seconds, then double to a five-minute cap. Schedule the final retry for the deadline when the next normal delay would cross it. A retry may run later when capacity is unavailable. Carry the first failure timestamp through confirmed retry publishes. A crash before the first confirmed publish can extend the window because the source record remains eligible for redelivery.
