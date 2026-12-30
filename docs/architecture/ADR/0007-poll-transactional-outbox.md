<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Poll the Transactional Outbox for Kafka Publication

![ADR-0007](https://img.shields.io/badge/ADR--0007-9E1B32?style=flat-square)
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
    Java Events Platform
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Distributed Consistency
  </div>
</div>

---

## Context

ADR-0006 records integration events atomically with business changes.
Multiple relay instances must cooperate without blocking participation
or allowing a delayed message to be overtaken by its successors.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Polling Relay with Row-Level Locks</h3>
  <p>Publish one committed message per <strong>READ COMMITTED</strong> transaction. Hold its outbox row lock through the bounded Kafka send and outcome update.</p>
  <hr>
  <p>The relay takes no business event locks. Publication is opt-in and provides at-least-once delivery.</p>
</div>

### Publication Protocol

1. Start a fresh transaction outside all business transactions.
2. Find the first due, unpublished row by sequence with no earlier
   unpublished row for its business event. The predecessor check includes
   rows that are locked or waiting for retry.
3. Lock only the candidate with `FOR UPDATE SKIP LOCKED`. An empty result
   ends this cycle. Other workers may progress on independent events.
4. Send the stored envelope keyed by `eventId` and wait for acknowledgment.
5. On acknowledgment, set `published_at`. On a publication error, keep
   it null and schedule bounded exponential backoff from failure completion.
   Commit the outcome before starting the next message.
6. Interruptions and database failures abort the transaction. The next
   cycle can reclaim any row whose outcome did not commit.

```mermaid
sequenceDiagram
    participant Relay
    participant PostgreSQL
    participant Kafka
    Relay->>PostgreSQL: BEGIN and lock eligible outbox head
    Relay->>Kafka: Send with eventId key
    alt Acknowledged
        Kafka-->>Relay: Record metadata
        Relay->>PostgreSQL: Mark published and COMMIT
    else Send failure or timeout
        Relay->>PostgreSQL: Record retry deadline and COMMIT
    end
```

### Delivery and Ordering

Kafka and PostgreSQL commit independently. A timeout can hide a successful
send. A crash or rollback after acknowledgment can cause redelivery.
Retries reuse the stored UUID. Consumers must deduplicate by message ID
and process effects idempotently. Producer idempotence alone cannot
prevent duplicates across relay attempts.

Ordering applies to visible pending rows per business event. The business
lock serializes participating writers. Sequence allocation does not imply
global commit order. Partition ordering depends on stable key routing and
partition count. Late duplicate deliveries can follow newer messages.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Change Data Capture</h3>
    <p>Requires separate connector infrastructure and replication operations.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Claim and Release</h3>
    <p>Shortens transactions but requires leases, expiry and recovery of abandoned claims.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Polling with Row Locks</h3>
    <p>PostgreSQL releases ownership on commit, rollback or connection loss.</p>
  </div>
</div>

## Consequences

**Benefits** — One row has one active relay owner. Unrelated events
remain eligible during retries. No lease recovery job is required.

**Costs** — Each sender occupies a connection and an outbox lock during
broker I/O. A slow broker reduces throughput and can exhaust a shared
pool. Bound producer blocking and acknowledgment waits, size the pool
for business traffic and keep PostgreSQL idle transaction timeouts above
the expected send duration. A permanently failing head blocks that event
until operators correct the cause. No message expires automatically.

## Related Decisions

- [ADR-0006 — Transactional Outbox](0006-adopt-transactional-outbox-pattern.md)
- [Messaging operations](../../operations/messaging.md)
- [Integration contracts](../../messaging/event-contracts.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
