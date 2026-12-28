# Keep dead letters in Kafka

Use the Kafka dead-letter topic as the source for failed Order Submissions, their failure metadata, and alerts. Operators can inspect failures during a PostgreSQL outage. Alert on dead-letter arrivals and retain the original records for the configured retention period.

## Consequences

- Only authorized operators can replay selected records. Record the operator and original dead-letter topic, partition, and offset for each replay.
- A replay preserves the original order ID and payload and starts a fresh automatic recovery window. It uses the same idempotency and fleet-wide database budget as normal processing.
- An Order Submission Conflict is terminal and ineligible for replay.
