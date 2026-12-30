<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt the Transactional Inbox for Notifications

![ADR-0008](https://img.shields.io/badge/ADR--0008-9E1B32?style=flat-square)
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

The outbox relay can publish a message more than once. Kafka may also
redeliver a record after PostgreSQL commits and before the consumer offset
is stored. Notification processing needs a stable identity across both
failure windows, regardless of partition, offset or consumer group.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Transactional Inbox for Notifications</h3>
  <p>Use the integration message UUID as a <strong>PostgreSQL primary key</strong>. Claim it and persist the notification in one READ COMMITTED transaction.</p>
  <hr>
  <p>The Kafka listener returns only after commit or acknowledged dead-letter publication.</p>
</div>

### Processing Protocol

1. Validate the envelope, source key and required version 1 payload fields.
2. Insert the message UUID into `notification_inbox` with
   `ON CONFLICT (message_id) DO NOTHING`. A concurrent insert waits for
   the winning transaction to commit or roll back.
3. A duplicate performs no further write. A new `event.created` claim
   commits without a notification. Other claims create one notification
   using the [contract mapping](../../messaging/event-contracts.md#notification-policy).
4. Commit before returning to the record listener container. The container
   then commits the next source offset synchronously.

Both tables belong to notifications. Only the inbox is referenced by
the notification row. Business data and outbox retention are independent.
A persisted notification records intent and carries no delivery receipt.

### Failure and Replay

Database or unexpected processing failures propagate to the listener
container for unlimited retries with backoff. A rolled-back claim can
be acquired again. A committed claim prevents repeated effects when the
same UUID is replayed, even under a different group.

Invalid contracts go to a managed dead-letter topic without an inbox write.
The listener waits for broker acknowledgment. Failure or an ambiguous
timeout triggers retry. A crash after acknowledgment can duplicate a
dead-letter record. Kafka delivery remains at least once.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Check Before Insert</h3>
    <p>A separate existence query permits concurrent workers to observe the same missing claim.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>External Deduplication Cache</h3>
    <p>A cache write cannot share the local notification transaction and may expire before replay.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>PostgreSQL Transactional Inbox</h3>
    <p>A unique key arbitrates concurrent claims. Rollback releases the claim for retry.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Atomic inbox and notification persistence.</li>
      <li><span style="color: #D4475C;">◆</span> Durable deduplication across restarts.</li>
      <li><span style="color: #D4475C;">◆</span> Concurrent duplicate safety.</li>
      <li><span style="color: #D4475C;">◆</span> No reads of mutable participation state.</li>
      <li><span style="color: #D4475C;">◆</span> Independent consumer activation.</li>
      <li><span style="color: #D4475C;">◆</span> Explicit recovery for invalid contracts.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Growing inbox storage.</li>
      <li><span style="color: #D4475C;">◆</span> Database round trip per record.</li>
      <li><span style="color: #D4475C;">◆</span> Retries can delay subsequent records.</li>
      <li><span style="color: #D4475C;">◆</span> Dead-letter records may be duplicated.</li>
      <li><span style="color: #D4475C;">◆</span> Retention requires a replay policy.</li>
      <li><span style="color: #D4475C;">◆</span> Operators must inspect and replay corrected records.</li>
    </ul>
  </div>
</div>

## Related Decisions

- [ADR-0006 — Transactional Outbox](0006-adopt-transactional-outbox-pattern.md)
- [ADR-0007 — Polling Outbox Relay](0007-poll-transactional-outbox.md)
- [Messaging operations](../../operations/messaging.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
