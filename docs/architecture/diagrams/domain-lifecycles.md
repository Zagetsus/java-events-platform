<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Domain Lifecycles

Event, registration and waitlist entry are distinct domain
concepts with independent state transitions.

## Event Lifecycle

```mermaid
stateDiagram-v2
    direction LR

    [*] --> OPEN : Create event
    OPEN --> CANCELLED : Cancel event
    CANCELLED --> [*]
```

CANCELLED is terminal.

COMPLETED is represented in the domain status model, but the
event completion workflow is not currently exposed by the API.

## Registration Lifecycle

```mermaid
stateDiagram-v2
    direction LR

    [*] --> CONFIRMED : Direct registration or promotion
    CONFIRMED --> CANCELLED : Registration cancellation
    CONFIRMED --> CANCELLED : Event cancellation
    CANCELLED --> [*]
```

Only CONFIRMED registrations occupy event capacity.

A cancelled registration remains persisted as part of the
participant's participation history.

## Waitlist Entry Lifecycle

```mermaid
stateDiagram-v2
    direction LR

    [*] --> WAITING : Explicit enrollment
    WAITING --> PROMOTED : Automatic promotion
    WAITING --> WITHDRAWN : Participant withdrawal
    WAITING --> INVALIDATED : Event cancellation

    PROMOTED --> [*]
    WITHDRAWN --> [*]
    INVALIDATED --> [*]
```

Only WAITING entries are eligible for promotion.

PROMOTED, WITHDRAWN and INVALIDATED are terminal states.
Rejoining the waitlist requires the creation of a new entry.

The final pseudostate represents the end of the record's
lifecycle, not its physical deletion from the database.

## Domain Relationships

```mermaid
erDiagram
    EVENT ||--o{ REGISTRATION : contains
    EVENT ||--o{ WAITLIST_ENTRY : contains
```

Registrations and waitlist entries reference an event and a
participant identifier.

Participant and organizer identifiers do not currently
represent separate persisted domain entities.

Promotion creates a new confirmed registration and transitions
the corresponding waitlist entry to PROMOTED.

## Related Documentation

- [Business Rules](../../domain/business-rules.md)
- [Domain Glossary](../../domain/glossary.md)
- [Back to Architecture Overview](../overview.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
