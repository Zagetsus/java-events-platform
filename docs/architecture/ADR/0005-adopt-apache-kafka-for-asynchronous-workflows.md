# ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows

![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)
![Category](https://img.shields.io/badge/Category-Messaging-4169E1?style=flat-square)

| Metadata | Value |
|----------|-------|
| Date | 2026-12-30 |
| Author | Luan Verdelho |
| Category | Messaging & Distributed Workflows |

## Context

The Java Events Platform currently operates as a modular monolith,
using PostgreSQL transactions to enforce business invariants and
maintain consistency across events, registrations and waitlist entries.

Future capabilities, including asynchronous notifications and event-driven
integrations, require a reliable communication mechanism that does not
couple secondary workflows to synchronous business operations.

## Decision

Adopt Apache Kafka as the event streaming infrastructure for
asynchronous integration workflows.

Kafka will complement the existing modular monolith rather than
replace its transactional architecture.

PostgreSQL remains the authoritative source of business state.

### Technology

| Component | Technology |
|-----------|------------|
| Message broker | Apache Kafka |
| Metadata management | KRaft |
| Application integration | Spring for Apache Kafka |
| Local infrastructure | Docker Compose |
| Integration testing | Testcontainers |

## Architecture

```mermaid
flowchart LR
    Client[REST Client] --> App[Java Events Platform]
    App --> DB[(PostgreSQL)]

    App -. Planned relay .-> Kafka[(Apache Kafka)]
    Kafka -. Planned .-> Notifications[Notification Consumer]

    classDef planned stroke-dasharray: 5 5
    class Notifications planned
```

The application remains a modular monolith.

Asynchronous messaging infrastructure does not require the
immediate decomposition of existing modules into microservices.

## Delivery Strategy

The following principles will guide subsequent implementations:

- PostgreSQL remains the source of truth.
- Business transactions must not depend on direct broker availability.
- Domain event publication will use a transactional outbox.
- Consumers must support idempotent processing.
- Message delivery must tolerate duplicates and retries.
- Event contracts must support independent evolution.
- Ordering guarantees are limited to individual Kafka partitions.

Detailed publication and consumption strategies will be documented
in subsequent architectural decisions.

## Alternatives Considered

| Alternative | Decision | Rationale |
|-------------|----------|-----------|
| Synchronous integrations | Rejected for asynchronous workflows | Introduces temporal coupling |
| RabbitMQ | Not selected | Kafka better aligns with the event streaming objectives |
| PostgreSQL notifications | Not selected | Insufficient as the primary durable event streaming infrastructure |
| Apache Kafka | Accepted | Durable event streams, consumer groups and replay capabilities |

## Consequences

| Benefits | Trade-offs |
|----------|------------|
| Asynchronous processing | Additional infrastructure |
| Consumer independence | Operational complexity |
| Event replay capabilities | Event retention management |
| Horizontal consumer scaling | Partition ordering constraints |
| Reduced temporal coupling | Duplicate message handling |

## Scope

The initial implementation establishes local messaging infrastructure,
application connectivity and integration testing support.

Transactional outbox persistence, event publication, asynchronous
notifications and failure recovery will be implemented incrementally.

The single-node development broker is not a production-ready
high-availability deployment.

## References

- [ADR-0001 — Adopt Modular Monolith Architecture](0001-adopt-modular-monolith.md)
- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](0003-ensure-transactional-capacity-consistency.md)
- [Apache Kafka Documentation](https://kafka.apache.org/documentation/)
- [Spring for Apache Kafka](https://docs.spring.io/spring-kafka/reference/)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
