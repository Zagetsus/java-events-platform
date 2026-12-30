<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>


# Messaging Infrastructure

## Overview

The Java Events Platform uses Apache Kafka as its asynchronous
messaging infrastructure.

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

Kafka integration tests use Testcontainers and isolated broker instances.

The Docker Compose broker is not required by automated integration tests,
but a running Docker engine is required.

## Operational Limitations

- Single-node development broker.
- Plaintext communication.
- No production-grade authentication.
- No broker replication or high-availability guarantees.
- Explicit topic creation is required.

Transactional event publishing and asynchronous notification processing
will be introduced in subsequent development tasks.

## Related Documentation

- [ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows](../architecture/ADR/0005-adopt-apache-kafka-for-asynchronous-workflows.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>