<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>


# Messaging Infrastructure

## Overview

The platform records [integration events](../messaging/event-contracts.md)
in PostgreSQL. Kafka infrastructure is available for development and testing.
The polling relay is disabled by default. Business operations can commit while Kafka is offline.

The local environment uses a single-node KRaft broker managed
through Docker Compose.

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

Start the infrastructure above, wait for both services to become healthy
and launch the application with the relay enabled.

```bash
OUTBOX_PUBLISHER_ENABLED=true make run
```

Spring Kafka manages the integration topic through a `NewTopic` declaration
when the relay is enabled. Allow the application to describe and create
the topic, or provision it with matching settings. Broker topic
auto-creation stays disabled. If topic setup fails during an outage,
verify the topic after recovery and restart the application if needed.
Use the broker inspection commands below to confirm the topic exists.

Create a new event through the REST API and check its outbox row.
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

## Integration Testing

| Test | Scope |
|------|-------|
| `KafkaInfrastructureIntegrationTest` | Produce and consume a test record using an isolated Kafka broker |
| `OutboxPublisherIntegrationTest` | Kafka envelope, ordering, retries, interrupts and rollback after acknowledgment |
| `PostgresOutboxRepositoryTest` | PostgreSQL persistence, transaction requirements and rollback |
| `OutboxWorkflowIntegrationTest` | Seven contracts, rejections, failed appends and concurrent duplicate cancellation |

Testcontainers supplies isolated PostgreSQL and Kafka instances.
The repository and workflow tests require only PostgreSQL. Publisher
tests enable the relay with `scheduled=false` and call `publishOne()`
directly outside a transaction.

The Docker Compose broker is not required by automated integration tests,
but a running Docker engine is required.

## Operational Limitations

- Single-node development broker.
- Plaintext communication.
- No production-grade authentication.
- No broker replication or high-availability guarantees.
- Explicit topic creation is required.

Asynchronous notification processing remains planned.

## Related Documentation

- [ADR-0007 — Polling Outbox Relay](../architecture/ADR/0007-poll-transactional-outbox.md)
- [Integration Event Contracts](../messaging/event-contracts.md)
- [ADR-0006 — Adopt Transactional Outbox Pattern](../architecture/ADR/0006-adopt-transactional-outbox-pattern.md)
- [ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows](../architecture/ADR/0005-adopt-apache-kafka-for-asynchronous-workflows.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>