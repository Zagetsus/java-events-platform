<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt Transactional Outbox Pattern

![ADR-0006](https://img.shields.io/badge/ADR--0006-9E1B32?style=flat-square)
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
    Distributed Consistency
  </div>
</div>

---

## Context

The platform uses PostgreSQL transactions to guarantee consistency
across event management, participant registration and waitlist operations.

Introducing asynchronous messaging creates a dual-write problem:
persisting business state and publishing a Kafka message are independent
operations that cannot be treated as a single local database transaction.

A failure between these operations could result in committed business
changes without corresponding integration events, or published events
describing changes that were subsequently rolled back.

The existing transactional consistency guarantees must remain authoritative
when introducing asynchronous integration workflows.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Atomic Event Persistence through Transactional Outbox</h3>
  <p>Adopt the <strong>Transactional Outbox Pattern</strong> to persist integration events within the same PostgreSQL transaction responsible for the corresponding business operation.</p>
  <hr>
  <p>A separate relay will publish committed outbox messages to Apache Kafka asynchronously, preserving business consistency independently of broker availability.</p>
</div>

### Atomic Persistence

Business state changes and integration event persistence must
participate in the same database transaction.

Outbox persistence must require an existing transaction rather
than creating an independent transactional boundary.

If either operation fails, the entire transaction must roll back.

```mermaid
sequenceDiagram
    participant UC as Use Case
    participant DB as PostgreSQL
    participant Relay as Outbox Relay
    participant Kafka as Apache Kafka

    UC->>DB: Begin transaction
    UC->>DB: Persist business state
    UC->>DB: Persist outbox message

    alt Successful transaction
        UC->>DB: Commit
        Relay->>DB: Retrieve pending message
        Relay->>Kafka: Publish message
        Kafka-->>Relay: Acknowledge
        Relay->>DB: Mark message as published
    else Transaction failure
        UC->>DB: Rollback
        Note over DB: Business state and outbox message rolled back
    end
```

The polling relay is specified in [ADR-0007](0007-poll-transactional-outbox.md).

### Event Envelope

Each integration event will contain:

| Field | Purpose |
|-------|---------|
| ID | Globally unique message identifier |
| Event ID | Identifier of the business event |
| Type | Semantic event classification |
| Version | Integration event contract version |
| Occurred At | Time of the business occurrence |
| Payload | Immutable JSON representation of event-specific data |

The message identifier and business event identifier represent
different concepts and must not be used interchangeably.

Event contracts must evolve independently of persistence models
and internal domain implementation details.

### Transactional Guarantees

The implementation must ensure that:

- Business state and outbox insertion succeed or fail atomically.
- Rolled-back operations do not generate publishable messages.
- Message publication does not occur within business transactions.
- Kafka availability is not required to commit business operations.
- Published messages are acknowledged by the broker before being
  marked as published.

### Delivery Semantics

The outbox relay will target at-least-once delivery.

A failure after broker acknowledgement but before updating the outbox
publication state may result in duplicate message delivery.

Consumers must therefore implement idempotent processing based on
the unique message identifier.

Exactly-once processing is not assumed.

### Ordering Strategy

A database-generated identity sequence will support deterministic
pending-message selection.

The sequence does not represent transaction commit order.

Related participation events may use the business event identifier
as the Kafka partition key.

The relay serializes visible pending messages per business event.

### Persistence Strategy

The outbox will use a dedicated PostgreSQL table containing
immutable event data and publication metadata.

Publication state will be represented by a nullable publication
timestamp, avoiding redundant status fields.

A partial index will support the selection of unpublished messages.

Outbox retention will remain independent of the originating business
entities. Foreign keys to business tables will not be introduced.

### Implementation Scope

The event, registration and waitlist workflows persist
[seven integration contracts](../../messaging/event-contracts.md).
The infrastructure adapter associates each type with its own version
and serializes immutable payload records with explicit JSON property
names. A dedicated mapper isolates these payloads from HTTP configuration.
Task 4.2C preserves all version 1 shapes and the existing envelope.

Task 4.3 adds opt-in Kafka publication. Task 4.4 adds the [notification inbox](0008-adopt-transactional-inbox.md).

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Direct Publication</h3>
    <p>Publishes messages directly from business workflows, introducing a dual-write consistency problem between PostgreSQL and Kafka.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>After-Commit Publication</h3>
    <p>Publishes messages after successful database commits, but may lose events if the application terminates before publication.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Transactional Outbox</h3>
    <p>Persists integration events atomically with business state, enabling asynchronous and recoverable message publication.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Atomic business and event persistence.</li>
      <li><span style="color: #D4475C;">◆</span> Recoverable message publication.</li>
      <li><span style="color: #D4475C;">◆</span> Reduced dependency on broker availability.</li>
      <li><span style="color: #D4475C;">◆</span> Explicit integration event history.</li>
      <li><span style="color: #D4475C;">◆</span> Independent asynchronous workflows.</li>
      <li><span style="color: #D4475C;">◆</span> Preservation of local transactional guarantees.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Additional persistence requirements.</li>
      <li><span style="color: #D4475C;">◆</span> Outbox relay implementation complexity.</li>
      <li><span style="color: #D4475C;">◆</span> Eventual consistency across consumers.</li>
      <li><span style="color: #D4475C;">◆</span> Possible duplicate message delivery.</li>
      <li><span style="color: #D4475C;">◆</span> Retention and cleanup requirements.</li>
      <li><span style="color: #D4475C;">◆</span> Additional operational monitoring.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](0003-ensure-transactional-capacity-consistency.md)
- [ADR-0005 — Adopt Apache Kafka for Asynchronous Workflows](0005-adopt-apache-kafka-for-asynchronous-workflows.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>