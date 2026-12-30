<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Domain Glossary

This glossary defines the ubiquitous language used throughout
the Java Events Platform domain.

## Core Concepts

| Term | Definition |
|------|------------|
| Organizer | An individual responsible for creating and managing events. |
| Event | A scheduled activity with a defined capacity and lifecycle. |
| Participant | An individual who intends to attend an event. |
| Capacity | The maximum number of confirmed participants allowed in an event. |
| Available Spot | An unoccupied unit of an event's capacity. |
| Registration | A record representing a participant's association with an event, including its participation lifecycle. |
| Confirmed Registration | An active registration that occupies one unit of event capacity. |
| Overbooking | A violation in which confirmed registrations exceed the event capacity. |

## Waitlist

| Term | Definition |
|------|------------|
| Waitlist | An ordered collection of participants waiting for available event capacity. |
| Waitlist Entry | A record representing a participant's intention to attend a full event when capacity becomes available. |
| Active Waitlist Entry | A waitlist entry currently in the WAITING state. |
| Enrollment | The explicit operation of adding an eligible participant to an event waitlist. |
| FIFO | First In, First Out. The ordering policy used to determine promotion priority. |
| Queue Sequence | A database-generated ordering value assigned to a waitlist entry during persistence. |
| Promotion | The atomic creation of a confirmed registration and transition of its corresponding waitlist entry to PROMOTED. |
| Withdrawal | The voluntary termination of an active waitlist entry before promotion. |
| Waitlist Priority | The rule preventing direct registrations from bypassing participants eligible for promotion. |
| Invalidation | The termination of an active waitlist entry caused by event cancellation. |

## Participation Lifecycle

| Term | Definition |
|------|------------|
| Registration Cancellation | The termination of a confirmed registration, releasing its occupied capacity. |
| Event Cancellation | The termination of an open event and its active participation. |
| Terminal State | A lifecycle state from which an existing participation record cannot return to its active state. |
| Participation History | Historical registration and waitlist records retained after cancellation, promotion, withdrawal or invalidation. |

## Event States

| State | Description |
|-------|-------------|
| OPEN | The event is open to eligible participation operations. |
| CANCELLED | The event has been cancelled and no longer accepts new participation. |
| COMPLETED | Represents a completed event. The completion workflow is not yet exposed by the API. |

## Registration States

| State | Description |
|-------|-------------|
| CONFIRMED | The participant holds an active registration and occupies event capacity. |
| CANCELLED | The registration is no longer active and does not occupy event capacity. |

## Waitlist States

| State | Description |
|-------|-------------|
| WAITING | The participant is waiting for available capacity. |
| PROMOTED | The participant has received a confirmed registration through waitlist promotion. |
| WITHDRAWN | The participant voluntarily left the waitlist. |
| INVALIDATED | The entry was terminated due to event cancellation. |

## Consistency Concepts

| Term | Definition |
|------|------------|
| Domain Invariant | A condition that must remain true across valid domain operations. |
| Transactional Boundary | The scope within which a group of state changes must commit or roll back together. |
| Event-Level Lock | A pessimistic database lock on an event row used to coordinate concurrent participation operations. |
| Atomicity | The guarantee that a group of related changes either completes entirely or has no persistent effect. |

## Related Documentation

- [Business Rules](business-rules.md)
- [Architecture Overview](../architecture/overview.md)
- [Domain Lifecycle Diagrams](../architecture/diagrams/domain-lifecycles.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>