<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Ensure Transactional Capacity Consistency

![ADR-0003](https://img.shields.io/badge/ADR--0003-9E1B32?style=flat-square)
![Status](https://img.shields.io/badge/Status-Accepted-238636?style=flat-square)

<div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 24px; margin: 24px 0;">
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">DATE</span>
    <br>
    2026-12-28
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">AUTHOR</span>
    <br>
    Luan Verdelho
  </div>
  <div>
    <span style="color: #D4475C; font-weight: bold; font-size: 12px; letter-spacing: 1.5px;">CATEGORY</span>
    <br>
    Concurrency Control
  </div>
</div>

---

## Context

The platform must ensure that confirmed registrations never exceed
an event's maximum capacity and that participants cannot hold
multiple active registrations for the same event.

Concurrent registration requests introduce race conditions when
capacity validation and registration persistence are performed
without a shared transactional boundary.

The consistency strategy must preserve domain independence,
prevent overbooking and support future waitlist promotion
and event cancellation workflows.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Pessimistic Row-Level Locking</h3>
  <p>Adopt <strong>PostgreSQL row-level locking</strong> through <strong>SELECT FOR UPDATE</strong>, combined with transaction-scoped capacity validation and database-level uniqueness.</p>
  <hr>
  <p>Each event row will act as the coordination point for operations affecting its registration capacity. Transactions involving different events may proceed independently.</p>
</div>

### Transactional Protocol

Registration workflows will execute within a single database
transaction using `READ COMMITTED` isolation.

The event row must be locked before evaluating registration
eligibility, duplicate registrations and available capacity.

```sql
SELECT id, capacity, status, starts_at
FROM events
WHERE id = :eventId
FOR UPDATE;
```

Once the event lock is acquired:

1. Verify that the event is open and read the application clock to ensure the start is still in the future.
2. Verify that the participant has no confirmed registration.
3. Count confirmed registrations in a separate SQL statement.
4. Verify available capacity.
5. Verify waitlist priority and persist the registration and its outbox message.
6. Commit the transaction.

Any failure must roll back the transaction.

### Database Constraints

A partial unique index will prevent duplicate confirmed
registrations for the same participant and event.

```sql
CREATE UNIQUE INDEX uq_registrations_active_participant
ON registrations (event_id, participant_id)
WHERE status = 'CONFIRMED';
```

Cancelled registrations will remain stored without preventing
future valid registrations.

### Transaction Boundaries

The infrastructure layer wraps each write use case in a writable
`READ_COMMITTED` transaction with `PROPAGATION_REQUIRED`. Event locks,
repository mutations and outbox appends require an active transaction
through `MANDATORY`. The application remains responsible for acquiring
the event lock before changing participation.

### Outer Transactions — Task 4.2C

With no outer transaction the use case opens its own. A caller composing
write use cases must explicitly declare a writable `READ_COMMITTED`
transaction. All business changes and outbox rows then share the caller's
commit or rollback.

The JDBC transaction manager validates existing transactions. A read-only
transaction or a different isolation level causes
`IllegalTransactionStateException` before the use case runs. In particular,
a repeatable-read snapshot could hide registrations committed while a
request waited for the event lock.

Spring records `ISOLATION_DEFAULT` as unknown in transaction synchronization.
It cannot verify the explicit isolation request against that metadata,
even if the PostgreSQL connection defaults to read committed. A default
outer transaction is therefore rejected. No independent transaction is
started to bypass the caller's boundary.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Optimistic Locking</h3>
    <p>Detects concurrent modifications through version-based updates, but requires version management, conflict resolution and transaction retries.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Atomic Conditional Update</h3>
    <p>Provides efficient capacity reservation but introduces a separate registration counter that must remain consistent with persisted registrations.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Serializable Isolation</h3>
    <p>Provides strong transaction isolation but introduces serialization failures and the need to implement transaction retry mechanisms.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Pessimistic Locking</h3>
    <p>Provides explicit concurrency coordination at the event level without maintaining additional counters or distributed locking infrastructure.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Prevention of overbooking through transactional coordination.</li>
      <li><span style="color: #D4475C;">◆</span> Database-level duplicate registration prevention.</li>
      <li><span style="color: #D4475C;">◆</span> Independent processing of different events.</li>
      <li><span style="color: #D4475C;">◆</span> No additional registration counter.</li>
      <li><span style="color: #D4475C;">◆</span> Foundation for consistent waitlist promotion.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Serialized capacity-related writes for the same event.</li>
      <li><span style="color: #D4475C;">◆</span> Potential lock contention for popular events.</li>
      <li><span style="color: #D4475C;">◆</span> Additional confirmed registration count queries.</li>
      <li><span style="color: #D4475C;">◆</span> Requirement for short-lived transactions.</li>
      <li><span style="color: #D4475C;">◆</span> Consistent locking protocol across all capacity-related workflows.</li>
    </ul>
  </div>
</div>

## Validation Strategy

Concurrency and transactional behavior will be validated
against real PostgreSQL instances using Testcontainers.

- Concurrent requests competing for the last available spot.
- Concurrent registrations from the same participant.
- Registration rejection when capacity is reached.
- Capacity release after registration cancellation.
- Transaction rollback without partial persistence.
- Concurrent registrations for independent events.

Concurrent requests must execute within independent
transactions, and assertions must verify the final
persisted state.

## Implementation Notes — Phase 3

The event-level locking protocol is now applied across the
implemented participation workflows:

- Participant registration and cancellation.
- Waitlist enrollment and withdrawal.
- Automatic waitlist promotion.
- Event cancellation and participation invalidation.

All these workflows coordinate through the same event row and
execute within transaction boundaries using READ COMMITTED
isolation.

The database remains responsible for uniqueness guarantees within
each persistence model. Cross-model participation consistency
is enforced through shared application transaction boundaries.

Concurrency and rollback scenarios are validated using real
PostgreSQL integration tests.

The SQL examples in this ADR illustrate the consistency strategy.
The Flyway migrations remain the authoritative database schema.

See [ADR-0004](0004-adopt-transactional-waitlist-promotion.md)
for the waitlist-specific transactional protocol.

### Related Domain Rules

- [Business Rules](../../domain/business-rules.md)
- [Domain Glossary](../../domain/glossary.md)

## Related Decisions

- [ADR-0001 — Adopt Modular Monolith Architecture](0001-adopt-modular-monolith.md)
- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](0002-adopt-postgresql-and-jdbc-persistence.md)

## References

- [PostgreSQL — Explicit Locking](https://www.postgresql.org/docs/17/explicit-locking.html)
- [PostgreSQL — Transaction Isolation](https://www.postgresql.org/docs/17/transaction-iso.html)
- [PostgreSQL — Partial Indexes](https://www.postgresql.org/docs/17/indexes-partial.html)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>