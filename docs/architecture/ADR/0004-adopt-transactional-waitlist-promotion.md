
<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Adopt Transactional Waitlist Promotion

![ADR-0004](https://img.shields.io/badge/ADR--0004-9E1B32?style=flat-square)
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
    Domain Architecture
  </div>
</div>

---

## Context

The platform must support participants who wish to attend events
that have reached their maximum capacity.

When a confirmed registration is cancelled, the available capacity
must be offered to the next eligible participant according to
the established waiting order.

The waitlist mechanism must preserve fairness, prevent duplicate
participation and maintain transactional consistency under
concurrent registration, cancellation and withdrawal operations.

The existing capacity consistency strategy must remain authoritative
across both registration and waitlist operations.

## Decision

<div style="border-left: 4px solid #9E1B32; background: rgba(158,27,50,0.08); padding: 20px; border-radius: 0 6px 6px 0;">
  <img src="https://img.shields.io/badge/ACCEPTED-238636?style=flat-square" alt="Accepted" />
  <h3>Independent Waitlist with Synchronous Transactional Promotion</h3>
  <p>Adopt an independent <strong>Waitlist domain model</strong> with deterministic FIFO ordering and synchronous participant promotion.</p>
  <hr>
  <p>Registration cancellation and waitlist promotion will execute within the same database transaction, following the event-level locking strategy established in ADR-0003.</p>
</div>

### Domain Separation

Waitlist entries and confirmed registrations represent distinct
business concepts and will maintain independent lifecycles.

A waitlist entry represents the intention to participate in an event
when capacity becomes available, rather than a confirmed registration.

The waitlist module will maintain its own domain model, persistence
contracts and application use cases.

### Queue Ordering

Waitlist entries will be processed according to a First In,
First Out (FIFO) strategy.

Ordering will be determined by a database-generated monotonic
sequence rather than exclusively by registration timestamps.

Queue insertion will follow the event-level locking protocol
to establish deterministic ordering under concurrent operations.

Sequence gaps are acceptable and do not affect FIFO behavior.

### Enrollment Policy

Joining the waitlist requires explicit participant intent.

A registration request rejected due to insufficient capacity
will not automatically create a waitlist entry.

The waitlist participation port returns the locked event's start time,
status and capacity. Enrollment requires an open, full event and a clock
reading strictly before the start. The use case reads the clock after
acquiring the lock and reuses that instant for enrollment and its outbox
message. At or after the start, an open event rejects enrollment with
`EVENT_ALREADY_STARTED`.

A participant must not simultaneously hold a confirmed
registration and an active waitlist entry for the same event.

### Transactional Promotion

When a confirmed registration is cancelled, the platform will:

1. Acquire the event-level pessimistic lock.
2. Validate and cancel the confirmed registration.
3. Verify event eligibility and available capacity.
4. Select the oldest eligible active waitlist entry.
5. Create a confirmed registration for the selected participant.
6. Mark the waitlist entry as promoted.
7. Commit the transaction.

If promotion fails, the transaction must roll back to prevent
partial state transitions.

If no eligible waitlist entry exists, the cancellation may
complete without a promotion.

Direct registration requests must not bypass eligible
participants already waiting for available capacity.

### Consistency Boundaries

All operations affecting event capacity or waitlist eligibility
must follow the same event-level locking protocol.

Database constraints will enforce uniqueness within each
persistence model.

Cross-module participation invariants will be enforced within
the shared transactional consistency boundary.

Event cancellation must invalidate confirmed registrations and
active waitlist entries without triggering participant promotion.

## Considered Alternatives

<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px;">
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/NOT_SELECTED-52525B?style=flat-square" alt="Not selected" />
    <h3>Unified Registration Lifecycle</h3>
    <p>Represents waiting participants through additional registration statuses, reducing the number of domain models but coupling distinct business lifecycles.</p>
  </div>
  <div style="padding: 16px; background: rgba(128,128,128,0.06); border-top: 3px solid #52525B; border-radius: 6px;">
    <img src="https://img.shields.io/badge/DEFERRED-B45309?style=flat-square" alt="Deferred" />
    <h3>Asynchronous Promotion</h3>
    <p>Decouples cancellation from participant promotion through messaging, but introduces eventual consistency, delivery guarantees and additional coordination requirements.</p>
  </div>
  <div style="padding: 16px; background: rgba(158,27,50,0.08); border-top: 3px solid #9E1B32; border-radius: 6px;">
    <img src="https://img.shields.io/badge/SELECTED-238636?style=flat-square" alt="Selected" />
    <h3>Transactional Waitlist</h3>
    <p>Preserves independent domain lifecycles while providing deterministic ordering and atomic participant promotion through a shared transactional boundary.</p>
  </div>
</div>

## Consequences

<div style="display: grid; grid-template-columns: 1fr 1fr; gap: 32px;">
  <div>
    <img src="https://img.shields.io/badge/BENEFITS-9E1B32?style=for-the-badge" alt="Benefits" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Deterministic FIFO ordering.</li>
      <li><span style="color: #D4475C;">◆</span> Atomic participant promotion.</li>
      <li><span style="color: #D4475C;">◆</span> Strong transactional consistency.</li>
      <li><span style="color: #D4475C;">◆</span> Independent domain lifecycles.</li>
      <li><span style="color: #D4475C;">◆</span> Prevention of capacity violations.</li>
      <li><span style="color: #D4475C;">◆</span> Reduced infrastructure complexity.</li>
    </ul>
  </div>
  <div>
    <img src="https://img.shields.io/badge/TRADE--OFFS-9E1B32?style=for-the-badge" alt="Trade-offs" />
    <ul style="list-style: none; padding-left: 4px; font-size: 15px; line-height: 1.8;">
      <li><span style="color: #D4475C;">◆</span> Increased cancellation transaction duration.</li>
      <li><span style="color: #D4475C;">◆</span> Potential contention for popular events.</li>
      <li><span style="color: #D4475C;">◆</span> Additional cross-module coordination.</li>
      <li><span style="color: #D4475C;">◆</span> Cancellation depends on successful promotion when applicable.</li>
      <li><span style="color: #D4475C;">◆</span> Asynchronous scalability deferred.</li>
    </ul>
  </div>
</div>

## Implementation Notes — Phase 3

The transactional waitlist strategy has been implemented using
an independent domain model and PostgreSQL persistence.

The implementation includes:

- Deterministic FIFO ordering using database-generated identity sequences.
- Partial unique indexes for active waitlist entries.
- Conditional persistence updates protecting terminal states.
- Explicit REST operations for enrollment and withdrawal.
- Synchronous promotion within the registration cancellation transaction.
- Cross-module participation coordination through infrastructure adapters.
- Event cancellation without automatic promotion.

### Observability

Waitlist enrollment and withdrawal are instrumented through
business operation timers and structured logs.

The promotion counter is incremented only after confirmation
of the enclosing database transaction.

Rolled-back promotions must not contribute to the successful
promotion count.

### Validation Strategy

The implementation is validated through domain, application,
persistence, concurrency and observability tests.

Validation covers:

- Duplicate active waitlist entries.
- Deterministic queue ordering.
- Enrollment and withdrawal eligibility.
- Automatic promotion and waitlist priority.
- Concurrent enrollment, cancellation and withdrawal.
- Rollback of incomplete promotion workflows.
- Event cancellation and participation invalidation.
- Commit-aware promotion metrics.

### Related Domain Rules

- [Business Rules](../../domain/business-rules.md)
- [Domain Glossary](../../domain/glossary.md)
- [Observability](../../operations/observability.md)

## Related Decisions

- [ADR-0001 — Adopt Modular Monolith Architecture](0001-adopt-modular-monolith.md)
- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](0003-ensure-transactional-capacity-consistency.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
