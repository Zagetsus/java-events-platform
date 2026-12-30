<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Business Rules

This document defines the business rules and invariants governing
event management, registrations and waitlist participation.

Business rule identifiers are stable references and must not be
renumbered or reused.

## Implementation Status

The rules described in this document reflect the domain behavior
established through task 4.2C, except those explicitly marked as planned.

## Event Management

| ID | Business Rule |
|----|---------------|
| BR-001 | Only the event organizer can manage their event. **Planned:** authorization is not yet enforced. |
| BR-002 | An event must have a positive maximum capacity. |
| BR-003 | At creation, the start time must be strictly in the future after truncation to microseconds. |
| BR-004 | Only open events can accept new registrations, strictly before the event starts. |
| BR-005 | Cancelled events cannot be reopened. |
| BR-016 | An event title must be non-blank and contain at most 255 Unicode code points after trimming. |
| BR-017 | Newly created events are initially open for registrations. |

## Registration

| ID | Business Rule |
|----|---------------|
| BR-006 | A participant cannot have more than one active registration for the same event. |
| BR-007 | The number of confirmed registrations must never exceed the event capacity. |
| BR-008 | A confirmed registration can be cancelled before the event starts. |
| BR-009 | Cancelling a confirmed registration releases an occupied spot, which may be reassigned immediately through waitlist promotion. |
| BR-019 | Direct registrations must not bypass participants already waiting for available capacity. |

## Waitlist

| ID | Business Rule |
|----|---------------|
| BR-010 | Participants may explicitly join the waitlist of a full, open event strictly before it starts. Rejected registration requests do not automatically create waitlist entries. |
| BR-011 | Waitlist entries follow deterministic first-in, first-out (FIFO) ordering based on a database-generated queue sequence. |
| BR-012 | When a registration cancellation releases a spot in an open event before its start, the oldest eligible waiting participant is automatically promoted within the same transaction. |
| BR-013 | Participants may withdraw only while their waitlist entry is in the WAITING state. |
| BR-014 | A participant cannot simultaneously hold a confirmed registration and an active waitlist entry for the same event. |
| BR-018 | A participant cannot have more than one active waitlist entry for the same event. |
| BR-020 | Terminal waitlist entries cannot return to the WAITING state. Rejoining requires a new entry and is subject to current enrollment eligibility. |

## Event Cancellation

| ID | Business Rule |
|----|---------------|
| BR-015 | Cancelling an event cancels all confirmed registrations and invalidates all waiting entries without triggering participant promotion. Existing terminal participation states remain unchanged. |
| BR-021 | Only open events may be cancelled. |

## Participation History

| ID | Business Rule |
|----|---------------|
| BR-022 | Registration cancellation, waitlist withdrawal, promotion and invalidation preserve historical participation records rather than physically deleting them. |

## Domain Invariants

The following invariants must hold regardless of the number of
concurrent requests or the order in which they are received.

- Confirmed registrations must never exceed the event capacity.
- A participant must never occupy multiple spots in the same event.
- A participant cannot simultaneously be confirmed and waiting
  for the same event.
- A participant cannot hold multiple active waitlist entries.
- Cancelled events must not accept registrations or waitlist enrollment.
- Cancelled events must not trigger waitlist promotion.
- Terminal participation states must not be overwritten by
  subsequent participation operations.

## Transactional Guarantees

All implemented operations affecting event capacity or active
participation must follow the same event-level locking protocol.

### Enrollment Cutoff

Registration and waitlist enrollment read the application clock after
locking the event. For an open event, `now >= startsAt` rejects either
request with HTTP 409 and reason `EVENT_ALREADY_STARTED`. A request that
waits for the lock until the start time is ineligible. Rejections create
no participation records or integration events. This cutoff does not
change the event status or the rules for withdrawing a waiting entry.

### Registration Cancellation and Promotion

Registration cancellation and automatic waitlist promotion
must execute within the same database transaction.

If the event is eligible for promotion and available capacity
exists, the oldest WAITING entry is selected according to FIFO
ordering.

If promotion fails, the entire transaction must roll back.

If no promotion is applicable, registration cancellation may
complete independently.

An inconsistent candidate that already holds a confirmed
registration is treated as an invariant violation. It must
not be silently skipped.

### Event Cancellation

Event cancellation, confirmed registration cancellation and active
waitlist invalidation must execute atomically.

If any operation fails, all state changes must roll back.

Event cancellation must never trigger automatic waitlist promotion.

### Queue Ordering

FIFO ordering is based on the queue sequence assigned during
waitlist persistence, not exclusively on enrollment timestamps.

Sequence values do not need to be contiguous.

Only WAITING entries participate in promotion selection.

## Enforcement Strategy

| Invariant | Enforcement |
|-----------|-------------|
| Title length | Trimmed Unicode code point count in HTTP and domain validation, PostgreSQL character count in storage |
| Future start | Microsecond precision at creation, post-lock clock check for enrollment |
| Positive event capacity | Domain validation and database constraints |
| Unique confirmed registration | Application validation and partial unique index |
| Unique waiting entry | Application validation and partial unique index |
| Registration capacity | Event-level lock and transaction-scoped validation |
| Cross-model participation consistency | Shared transactional boundary |
| FIFO ordering | Database-generated sequence and ordered selection |
| Terminal waitlist states | Domain transitions and conditional persistence updates |
| Atomic cancellation and promotion | Database transaction |
| Organizer authorization | Planned application security enforcement |

## Related Documentation

- [Domain Glossary](glossary.md)
- [Architecture Overview](../architecture/overview.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](../architecture/ADR/0003-ensure-transactional-capacity-consistency.md)
- [ADR-0004 — Adopt Transactional Waitlist Promotion](../architecture/ADR/0004-adopt-transactional-waitlist-promotion.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>