<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>


# Messaging Infrastructure

## Overview

The platform records [integration events](../messaging/event-contracts.md)
in PostgreSQL. Kafka infrastructure is available for development and testing.
The application does not yet publish outbox messages to Kafka.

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

## Outbox Inspection

Run `make db` and inspect the committed messages for a business event.
Replace the example UUID with the event ID returned by the API.

```sql
SELECT outbox_sequence, id, event_type, event_version, occurred_at, published_at
FROM outbox_messages
WHERE event_id = 'a20b4be1-f85d-4c17-b72d-d673e8445878'
ORDER BY outbox_sequence;
```

Business changes and outbox inserts share one transaction. A failed append
rolls back the operation. Kafka availability does not affect the commit.
Messages remain pending with a null `published_at` until a relay is implemented.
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

## Integration Testing

| Test | Scope |
|------|-------|
| `KafkaInfrastructureIntegrationTest` | Produce and consume a test record using an isolated Kafka broker |
| `PostgresOutboxRepositoryTest` | PostgreSQL persistence, transaction requirements and rollback |
| `OutboxWorkflowIntegrationTest` | Seven contracts, rejections, failed appends and concurrent duplicate cancellation |

Testcontainers supplies isolated PostgreSQL and Kafka instances.
The outbox tests require only PostgreSQL.

The Docker Compose broker is not required by automated integration tests,
but a running Docker engine is required.

## Operational Limitations

- Single-node development broker.
- Plaintext communication.
- No production-grade authentication.
- No broker replication or high-availability guarantees.
- Explicit topic creation is required.

Kafka publication and asynchronous notification processing
will be introduced in subsequent development tasks.

## Related Documentation

- [Integration Event Contracts](../messaging/event-contracts.md)
- [ADR-0006 — Adopt Transactional Outbox Pattern](../architecture/ADR/0006-adopt-transactional-outbox-pattern.md)
- [ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows](../architecture/ADR/0005-adopt-apache-kafka-for-asynchronous-workflows.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>