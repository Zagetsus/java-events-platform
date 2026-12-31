<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Concurrency & Transactional Consistency

## Event-Level Coordination

Every implemented operation affecting event capacity or active
participation follows the same pessimistic locking protocol.

The event row acts as the coordination point for concurrent
operations involving the same event.

```mermaid
sequenceDiagram
    autonumber

    participant A as Transaction A
    participant DB as PostgreSQL
    participant B as Transaction B

    A->>DB: SELECT FOR UPDATE
    DB-->>A: Event lock acquired

    B->>DB: SELECT FOR UPDATE

    Note over B,DB: Waiting for event lock

    A->>DB: Count confirmed registrations
    DB-->>A: One spot available
    A->>DB: Insert confirmed registration
    A->>DB: COMMIT

    DB-->>B: Event lock acquired
    B->>DB: Count confirmed registrations
    DB-->>B: No capacity available
    B->>DB: ROLLBACK

    Note over A,B: Capacity invariant preserved
```

This scenario assumes two distinct eligible participants
competing for the last available spot of the same event.

Transaction B reads the current confirmed registration count
after acquiring the lock released by transaction A.

Operations affecting different events coordinate through
different event row locks.

## FIFO Ordering

```mermaid
flowchart LR

    RELEASE["Available spot"]

    subgraph QUEUE["Queue ordered by queue_sequence"]
        FIRST["Sequence 41 - WAITING"]
        SECOND["Sequence 44 - WITHDRAWN"]
        THIRD["Sequence 48 - WAITING"]

        FIRST --> SECOND --> THIRD
    end

    RELEASE -->|Select oldest WAITING| FIRST
    FIRST --> PROMOTED["PROMOTED"]
    PROMOTED --> REG["CONFIRMED registration"]

    classDef waiting fill:#172637,stroke:#7DA6D9,color:#F5F5F5
    classDef terminal fill:#30343B,stroke:#687384,color:#F5F5F5
    classDef success fill:#163628,stroke:#238636,color:#F5F5F5

    class FIRST,THIRD waiting
    class SECOND terminal
    class PROMOTED,REG success
```

Queue sequence values are illustrative.

The ordering is deterministic even when multiple entries share
the same timestamp. Sequence gaps do not affect fairness.

Terminal entries remain persisted but do not participate in
promotion selection.

## Atomic Promotion and Rollback

```mermaid
flowchart TB

    START["Begin cancellation transaction"]
    LOCK["Acquire event row lock"]
    CANCEL["Cancel existing registration"]
    ELIGIBLE{"Promotion applicable?"}
    INSERT["Create confirmed registration"]
    PROMOTE["Mark waitlist entry as PROMOTED"]
    SUCCESS{"All changes successful?"}
    COMMIT["Commit transaction"]
    ROLLBACK["Rollback transaction"]
    DONE["Cancellation completed"]
    ERROR["No partial state persisted"]

    START --> LOCK --> OWNER{"Registration belongs to event and actor?"}
    OWNER -->|Yes| CANCEL --> ELIGIBLE
    OWNER -->|No, return 404| ROLLBACK

    ELIGIBLE -->|No| COMMIT
    ELIGIBLE -->|Yes| INSERT --> PROMOTE --> SUCCESS

    SUCCESS -->|Yes| COMMIT
    SUCCESS -->|No| ROLLBACK

    INSERT -.->|Failure| ROLLBACK
    PROMOTE -.->|Failure| ROLLBACK

    COMMIT --> DONE
    ROLLBACK --> ERROR

    classDef success fill:#163628,stroke:#238636,color:#F5F5F5
    classDef failure fill:#451A1A,stroke:#9E1B32,color:#F5F5F5

    class COMMIT,DONE success
    class ROLLBACK,ERROR failure
```

The diagram focuses on promotion-related rollback scenarios.
Failures during locking, cancellation or validation also
terminate the transaction.

When promotion fails, the original registration remains
CONFIRMED and the candidate remains WAITING.

## Database and Application Guarantees

| Concern | Mechanism |
|---------|-----------|
| Duplicate confirmed registrations | Partial unique index and application validation |
| Duplicate waiting entries | Partial unique index and application validation |
| Event capacity | Shared event-level locking protocol |
| Cross-model participation consistency | Shared transaction |
| Deterministic FIFO | Identity sequence and ordered selection |
| Terminal waitlist state protection | Conditional persistence updates |
| Atomic promotion | Registration cancellation and promotion in one transaction |
| Atomic event cancellation | Event and participation invalidation in one transaction |

The combination of database constraints, explicit SQL and
transaction management ensures the consistency of implemented
application workflows.

External writes that bypass the application must respect the
same coordination protocol.

## Related Decisions

- [ADR-0002 — Adopt PostgreSQL and JDBC Persistence](../ADR/0002-adopt-postgresql-and-jdbc-persistence.md)
- [ADR-0003 — Ensure Transactional Capacity Consistency](../ADR/0003-ensure-transactional-capacity-consistency.md)
- [ADR-0004 — Adopt Transactional Waitlist Promotion](../ADR/0004-adopt-transactional-waitlist-promotion.md)

[Back to Architecture Overview](../overview.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
