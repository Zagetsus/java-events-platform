<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt Apache Kafka for Asynchronous Workflows

![ADR-0005](https://img.shields.io/badge/ADR--0005-9E1B32?style=flat-square)
![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0;">
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">DATE</span>
    <br>
    2026-12-30
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">AUTHOR</span>
    <br>
    Luan Verdelho
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Messaging & Distributed Workflows
  </div>
</div>

---

## Context

The Java Events Platform operates as a modular monolith,
using PostgreSQL transactions to enforce business invariants
and maintain consistency across events, registrations and
waitlist entries.

Future capabilities, including asynchronous notifications
and event-driven integrations, require a communication mechanism
that does not couple secondary workflows to synchronous
business operations.

The introduction of distributed infrastructure must preserve
the existing architectural boundaries and transactional guarantees.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Asynchronous Messaging with Apache Kafka</h3>
  <p>Adopt <strong>Apache Kafka</strong> as the event streaming infrastructure for asynchronous integration workflows.</p>
  <hr>
  <p>Kafka will complement the existing modular monolith without replacing PostgreSQL as the authoritative source of business state or weakening its transactional consistency guarantees.</p>
</div>

### Technology Selection

| Component | Technology |
|-----------|------------|
| Message broker | Apache Kafka |
| Metadata management | KRaft |
| Application integration | Spring for Apache Kafka |
| Local infrastructure | Docker Compose |
| Integration testing | Testcontainers |

### Architectural Boundaries

The platform will retain its modular monolith architecture.

Kafka integration will be implemented through infrastructure
adapters, preserving the dependency direction defined by
Hexagonal Architecture.

Domain models and application use cases must not depend directly
on Kafka producers, consumers or broker-specific APIs.

```mermaid
flowchart LR
    Client[REST Client] --> App[Java Events Platform]
    App --> DB[(PostgreSQL)]

    App -. Planned relay .-> Kafka[(Apache Kafka)]
    Kafka -. Planned .-> Notifications[Notification Consumer]

    classDef planned stroke-dasharray: 5 5
    class Notifications planned
```

The introduction of asynchronous infrastructure does not require
the immediate decomposition of existing modules into microservices.

### Transactional Boundaries

PostgreSQL remains the authoritative source of business state.

Synchronous business invariants, including event capacity,
registration uniqueness and deterministic waitlist promotion,
must remain protected by existing database transaction boundaries.

The messaging infrastructure must not introduce dependencies
on broker availability within these business transactions.

Integration event publication will follow the Transactional
Outbox Pattern defined in ADR-0006.

### Delivery Principles

Asynchronous workflows must account for:

- Duplicate message delivery.
- Idempotent consumer processing.
- Broker unavailability.
- Message publication failures.
- Event contract evolution.
- Partition-level ordering guarantees.
- Eventual consistency across consumers.

Detailed publication, consumption and recovery mechanisms
will be introduced incrementally.

### Development Infrastructure

The local environment uses a single-node Apache Kafka broker
with combined KRaft controller and broker roles.

Application connectivity is configured through Spring Kafka.

Kafka integration tests use isolated Testcontainers-managed broker
instances to avoid dependency on the local Docker Compose broker.

Topic creation is explicit, and automatic topic creation is disabled
in the local development configuration.

The single-node broker is not intended to represent a production-ready
or highly available Kafka deployment.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Synchronous Integration</h3>
    <p>Maintains direct communication between workflows, but introduces temporal coupling and increases dependency on the availability of secondary operations.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>RabbitMQ</h3>
    <p>Provides reliable asynchronous messaging and flexible routing capabilities, but Kafka better aligns with the platform's event streaming and replay objectives.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Apache Kafka</h3>
    <p>Establishes durable event streams, independent consumer groups and replay capabilities while supporting the incremental evolution of distributed workflows.</p>
  </div>
</div>

PostgreSQL notifications were also considered but were not selected
as the platform's primary durable event streaming mechanism.

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Asynchronous workflow execution.</li>
      <li><span style="color: #D4475C;">◆</span> Independent consumer groups.</li>
      <li><span style="color: #D4475C;">◆</span> Durable event streaming.</li>
      <li><span style="color: #D4475C;">◆</span> Event replay capabilities.</li>
      <li><span style="color: #D4475C;">◆</span> Horizontal consumer scalability.</li>
      <li><span style="color: #D4475C;">◆</span> Reduced temporal coupling.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Additional infrastructure requirements.</li>
      <li><span style="color: #D4475C;">◆</span> Increased operational complexity.</li>
      <li><span style="color: #D4475C;">◆</span> Event retention management.</li>
      <li><span style="color: #D4475C;">◆</span> Partition-level ordering constraints.</li>
      <li><span style="color: #D4475C;">◆</span> Duplicate message handling.</li>
      <li><span style="color: #D4475C;">◆</span> Additional monitoring and recovery mechanisms.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0001 — Adopt Modular Monolith Architecture](0001-adopt-modular-monolith.md)
- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](0003-ensure-transactional-capacity-consistency.md)
- [ADR-0006 — Adopt Transactional Outbox Pattern](0006-adopt-transactional-outbox-pattern.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>