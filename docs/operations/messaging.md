<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>


# Messaging Infrastructure

## Overview

The platform records [integration events](../messaging/event-contracts.md)
in PostgreSQL. Kafka infrastructure is available for development and testing.
The polling relay is disabled by default. Business operations can commit while Kafka is offline.

The local environment uses a single-node KRaft broker managed
through Docker Compose.

## Tracing delayed delivery

Flyway V8 adds a nullable `traceparent` to the outbox. Compare its trace ID
with the [structured logs](observability.md#distributed-tracing). The stored
span ID identifies the request-side parent. Kafka carries the producer span ID
for that attempt. A retry preserves the trace and message UUID while creating
a new span. The envelope and business payload remain unchanged.

Old rows and records with missing or invalid context still process normally
under fresh traces. Duplicate trace headers are ignored. Trace data never
participates in inbox deduplication. Use the message UUID to investigate
redelivery across disconnected traces.

## Local Environment

| Service | Address |
|---------|---------|
| PostgreSQL | localhost:5432 |
| Kafka | localhost:9092 |
| Kafka internal listener | kafka:29092 |
| KRaft controller | kafka:29093 |

## Starting Infrastructure

```bash
make up
make ps
```

## Local Activation

Start the infrastructure above and wait for PostgreSQL and Kafka to become healthy.
Before any `make run` command, configure [the trusted issuer and its public keys](../../README.md#run-the-application)
using `JWT_ISSUER_URI` and `JWT_JWK_SET_URI`. These settings apply even when
only one messaging component is enabled.

```bash
OUTBOX_PUBLISHER_ENABLED=true make run
```

Spring Kafka manages the integration topic through a `NewTopic` declaration
when either the relay or the notification consumer is enabled. Allow the application to describe and create
the topic, or provision it with matching settings. Broker topic
auto-creation stays disabled. If topic setup fails during an outage,
verify the topic after recovery and restart the application if needed.
Use the broker inspection commands below to confirm the topic exists.

Create an event through the REST API with an `ORGANIZER` bearer token and check its outbox row.
Enabling the relay also drains eligible historical rows. To pause polling,
restart with `OUTBOX_PUBLISHER_ENABLED=false`. In-flight sends may still
complete during shutdown.

## Outbox Inspection

Run `make db` and inspect the committed messages for a business event.
Replace the example UUID with the event ID returned by the API.

```sql
SELECT outbox_sequence, id, event_type, event_version, occurred_at, published_at,
       attempt_count, last_attempt_at, next_attempt_at, last_error
FROM outbox_messages
WHERE event_id = 'a20b4be1-f85d-4c17-b72d-d673e8445878'
ORDER BY outbox_sequence;
```

Business changes and outbox inserts share one transaction. A failed append
rolls back the operation. Kafka availability does not affect the commit.
A null `published_at` means pending. A non-null value records a Kafka
acknowledgment and a committed PostgreSQL update. V6 leaves published rows
published and initializes existing rows with zero tracked attempts and
no retry deadline.
Outbox retention is independent of the originating business records.

## Broker Inspection

List Kafka topics:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server kafka:29092 \
  --list
```

Inspect broker logs:

```bash
docker compose logs kafka --tail 100
```

## Application Configuration

| Environment Variable | Default |
|----------------------|---------|
| KAFKA_BOOTSTRAP_SERVERS | localhost:9092 |

All publisher properties use the `outbox.publisher.` prefix. Durations
use Spring units such as `ms`, `s` and `m`. Use whole milliseconds or larger.

| Property | Default | Purpose |
|----------|---------|---------|
| `enabled` | `false` | Enable relay and topic management |
| `scheduled` | `true` | Run automatic cycles when enabled |
| `poll-interval` | `2s` | Delay after each completed cycle |
| `max-messages` | `20` | Maximum attempts per cycle, including failures |
| `publication-timeout` | `10s` | Producer blocking and acknowledgment budget |
| `initial-backoff` | `1s` | First retry delay |
| `max-backoff` | `5m` | Maximum delay |
| `topic` | `events.integration` | Destination topic |
| `partitions` | `3` | Desired partition count |
| `replication-factor` | `1` | Replicas for a new topic on a local broker |

## Retry and Recovery

The relay locks one committed row per transaction. Its producer bounds
metadata and buffer waits with `max.block.ms`, sets request and delivery
timeouts to the configured publication timeout and uses zero linger.
Time spent inside `send` reduces the remaining acknowledgment wait.
These limits bound broker waits. Producer initialization, serialization,
database work and thread scheduling can add latency. Size the database
pool for a connection per active worker during this wait.

Each committed outcome increments `attempt_count` and records completion
in `last_attempt_at`. Failures store the exception class in `last_error`.
Retry starts at failure completion plus the initial delay, doubling after
each subsequent failure up to the cap. Success clears both retry fields.
There is no attempt limit. Database errors and interrupts roll back the
transaction without advancing the attempt counter.

Inspect the earliest pending sequence for a stalled event. Check broker
availability, topic permissions, record size and application logs by
message ID. Correct the cause and let the relay retry. A locked or delayed
predecessor blocks only its own event. Permanently failing messages remain
pending. Monitor backlog and storage externally.

A timeout may occur after the broker accepted a record. A successful send
can also precede a failed database commit. Both situations can cause
duplicates with the same message ID. Consumers must deduplicate by ID.
Keep the partition count stable to preserve event key routing. There is
no global ordering guarantee.

## Notification Consumer

Notification persistence is independent of the publisher. After `make up`,
run both components locally with the following command.

```bash
OUTBOX_PUBLISHER_ENABLED=true NOTIFICATIONS_ENABLED=true make run
```

Use `NOTIFICATIONS_ENABLED=true make run` to consume from an existing
broker without starting the relay. The consumer uses `outbox.publisher.topic`
and the integration topic partition and replication settings. Spring Kafka
also declares a distinct, single-partition dead-letter topic with the same
replication factor. Grant read and group permissions on the input and
write permissions on the dead-letter topic.

| Property | Default | Purpose |
|----------|---------|---------|
| `notifications.enabled` | `false` | Activate Kafka consumption and dead-letter topic management |
| `notifications.group-id` | `events-notifications-v1` | Stable consumer group |
| `notifications.dead-letter-topic` | `events.notifications.dlt` | Invalid records |
| `notifications.retry-delay` | `2s` | Fixed delay between retry attempts |
| `notifications.dead-letter-timeout` | `10s` | Shared budget for sending and waiting for acknowledgment |

A new group starts at the earliest retained offset. Existing groups resume
from committed offsets. Changing the group may replay history. The inbox
identity remains the message UUID across groups. Kafka auto-commit is
disabled. Each successful listener return triggers a synchronous offset
commit for that record.

### Inspecting persisted notifications

Use `make db` to compare claims with their optional notification records.

```sql
SELECT i.processed_at, i.message_id, i.event_id, i.event_type,
       n.notification_type, n.recipient_id
FROM notification_inbox i
LEFT JOIN notifications n USING (message_id)
ORDER BY i.processed_at DESC
LIMIT 20;
```

The [notification policy](../messaging/event-contracts.md#notification-policy)
intentionally leaves `event.created` without a notification. Rows represent
durable intent only. No external delivery takes place.

### Failure classification and replay

- **Database and unexpected processing failures** roll back the local
  transaction. The source record is retried indefinitely with fixed backoff.
  Correct the cause promptly because retries can stall assigned partitions.
- **Invalid records** include malformed JSON, mismatched keys, missing or
  invalid required fields, unknown types and unsupported versions. The
  listener sends the original key and value to the dead-letter topic with
  UTF-8 headers `source-topic`, `source-partition`, `source-offset` and
  `failure-reason`. Invalid records never claim the inbox.
- **Dead-letter send failure or timeout** leaves the offset uncommitted.
  The same retry policy applies. Time spent in `send` reduces the remaining
  acknowledgment wait. The shared producer bounds metadata and buffer waits
  with `max.block.ms` set to the shortest enabled publication timeout.
  Each sender retains its own overall wait budget.
- **Offset commit failure or crash** can replay committed work. The inbox
  prevents duplicate notification rows while claims are retained. A
  dead-letter send can succeed before a timeout or crash and produce
  duplicate dead letters. Kafka delivery remains at least once.

Inspect dead letters locally with the default topic name.

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server kafka:29092 --topic events.notifications.dlt \
  --from-beginning --property print.key=true --property print.headers=true
```

Review the reason and source coordinates. Correct the producer or deploy
support for the version first. Replay a valid record to the input topic
with the original message UUID and the matching business event key.
Check the inbox query above. Replaying a previously claimed UUID cannot
change its notification. Restrict access to dead letters because their
payloads can contain participant identifiers. Retain inbox claims for
the full replay horizon. V7 provides no automatic deletion.

## Troubleshooting Messaging

Start with the [Actuator measurements](observability.md#messaging-metrics).
Correlate warnings with PostgreSQL and Kafka using the same time window.

| Signal | Investigation |
|--------|---------------|
| Pending count or oldest age rises | Check publisher activation and `sampling_failed` warnings. Inspect the oldest unpublished row for each affected event. A deferred head blocks later rows for that event. |
| `retry_scheduled` increases | Check `last_error`, `attempt_count` and `next_attempt_at`. Verify broker connectivity, topic availability and write permissions. Allow the scheduled retry to reuse the original UUID. |
| `transaction_failed` increases | Check PostgreSQL connectivity, transaction errors and shutdown interrupts. Kafka may already have acknowledged the record. Compare message UUIDs before intervening. |
| `duplicate` increases | Check for group changes, offset commit failures and relay rollbacks. Compare inbox claims and notification rows by UUID. Preserve claims during recovery. |
| Processing `failed` increases | Inspect database availability and constraints. A retrying record can hold up its partition. Check group lag after restoring service. |
| Dead-letter `published` or `failed` increases | Match source partition and offset to the routing warning. Inspect headers for contract errors. For unconfirmed sends check topic access and broker health. Verify source group offsets separately before replay. |

Inspect the default consumer group locally.

```bash
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server kafka:29092 --describe --group events-notifications-v1
```

## Integration Testing

| Test | Scope |
|------|-------|
| `DistributedWorkflowE2ETest` | HTTP, scheduled relay, Kafka delivery, committed offsets and persisted notifications |
| `NotificationKafkaIntegrationTest` | Consumer mapping, duplicate delivery, rollback, offset and dead-letter recovery |
| `NotificationInboxIntegrationTest` | PostgreSQL claim races and rollback without Kafka |
| `KafkaInfrastructureIntegrationTest` | Produce and consume a test record using an isolated Kafka broker |
| `OutboxPublisherIntegrationTest` | Kafka envelope, ordering, retries, interrupts and rollback after acknowledgment |
| `PostgresOutboxRepositoryTest` | PostgreSQL persistence, transaction requirements and rollback |
| `OutboxWorkflowIntegrationTest` | Seven contracts, rejections, failed appends and concurrent duplicate cancellation |

Testcontainers supplies isolated PostgreSQL and Kafka instances.
`PostgresOutboxRepositoryTest` and `OutboxWorkflowIntegrationTest` require only PostgreSQL.
`OutboxPublisherIntegrationTest` enables the relay with `scheduled=false` and calls `publishOne()`
directly outside a transaction.

The Docker Compose broker is not required by automated integration tests,
but a running Docker engine is required.

### Distributed Workflow Testing

Run `make e2e` or `./gradlew test --tests '*DistributedWorkflowE2ETest'` with Docker running.
The same tests run under `make test` and `make verify`.

Spring Boot serves real HTTP requests on a random port. The scheduled relay and
notification consumer use isolated Kafka topics and a dedicated consumer group.
An independent reader compares Kafka records with PostgreSQL outbox sequence
numbers. Assertions wait for the notification group to commit the final offset.

| Scenario | Expected result |
|----------|-----------------|
| Participation lifecycle | A registers, B joins and is promoted when A cancels, C joins and withdraws, then the organizer cancels the event. Eight ordered messages reach the inbox. Seven produce notifications. Rejected registrations add no messages. |
| Publication recovery | An injected failure at the publisher port leaves the registration committed and the message pending with retry metadata. Restoring the port allows scheduled retry with the same UUID. Kafka stays available throughout. |
| Redelivery after acknowledgment | A PostgreSQL error before commit rolls back the publication marker after Kafka acknowledges the send. The relay sends the same UUID twice. The inbox permits one notification across both deliveries. |

The rollback scenario deliberately produces a database error in the scheduler logs.
The suite checks ordering for one event on a single partition. It does not exercise
broker failover, cross-partition ordering or external notification delivery.

## Operational Limitations

- Single-node development broker.
- Plaintext communication.
- No production-grade authentication.
- No broker replication or high-availability guarantees.
- Explicit topic creation is required.

Persisted notifications do not indicate external delivery.

## Related Documentation

- [ADR-0008 — Transactional Inbox](../architecture/ADR/0008-adopt-transactional-inbox.md)
- [ADR-0007 — Polling Outbox Relay](../architecture/ADR/0007-poll-transactional-outbox.md)
- [Integration Event Contracts](../messaging/event-contracts.md)
- [ADR-0006 — Adopt Transactional Outbox Pattern](../architecture/ADR/0006-adopt-transactional-outbox-pattern.md)
- [ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows](../architecture/ADR/0005-adopt-apache-kafka-for-asynchronous-workflows.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
