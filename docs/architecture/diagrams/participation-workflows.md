<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Participation Workflows

Controllers derive the actor UUID from the validated JWT subject after
role authorization. Registration and waitlist requests keep the required
`participantId` field. A mismatch returns 403 before the transaction.
No rejected ownership check produces an outbox message.

## Participant Registration

```mermaid
sequenceDiagram
    autonumber

    actor P as Participant
    participant API as RegistrationController
    participant UC as RegisterParticipantService
    participant DB as PostgreSQL

    P->>API: POST /events/{eventId}/registrations
    API->>UC: Execute registration as authenticated participant
    UC->>DB: BEGIN
    UC->>DB: Lock event FOR UPDATE
    DB-->>UC: Event state, start time and capacity
    UC->>UC: Check OPEN and current time before start
    UC->>DB: Check confirmed registration
    UC->>DB: Count confirmed registrations

    alt Event unavailable or registration rejected
        UC->>DB: ROLLBACK
        UC-->>API: Business rejection
        API-->>P: 404 or 409
    else Capacity available
        UC->>DB: Check active waitlist priority

        alt Waiting participants have priority
            UC->>DB: ROLLBACK
            UC-->>API: WAITLIST_PRIORITY
            API-->>P: 409 Conflict
        else Registration eligible
            UC->>DB: Insert CONFIRMED registration
            UC->>DB: COMMIT
            UC-->>API: Registration ID
            API-->>P: 201 Created
        end
    end
```

A registration rejected due to insufficient capacity does not
automatically create a waitlist entry.

## Waitlist Enrollment

```mermaid
sequenceDiagram
    autonumber

    actor P as Participant
    participant API as WaitlistController
    participant UC as JoinWaitlistService
    participant DB as PostgreSQL

    P->>API: POST /events/{eventId}/waitlist
    API->>UC: Execute enrollment as authenticated participant
    UC->>DB: BEGIN
    UC->>DB: Lock event FOR UPDATE
    DB-->>UC: Event state, start time and capacity
    UC->>UC: Check OPEN and current time before start
    UC->>DB: Check confirmed registration
    UC->>DB: Check existing WAITING entry
    UC->>DB: Count confirmed registrations

    alt Enrollment eligible
        UC->>DB: Insert WAITING entry
        DB-->>UC: Database assigns queue sequence
        UC->>DB: COMMIT
        UC-->>API: Waitlist entry ID
        API-->>P: 201 Created
    else Enrollment rejected
        UC->>DB: ROLLBACK
        UC-->>API: Business rejection
        API-->>P: 404 or 409
    end
```

Enrollment requires a full, open event that has yet to start and no
conflicting active participation.

## Waitlist Withdrawal

```mermaid
sequenceDiagram
    autonumber

    actor P as Participant
    participant API as WaitlistController
    participant UC as WithdrawWaitlistService
    participant DB as PostgreSQL

    P->>API: DELETE /events/{eventId}/waitlist/{entryId}
    API->>UC: Execute withdrawal with actor UUID
    UC->>DB: BEGIN
    UC->>DB: Lock event FOR UPDATE
    UC->>DB: Find entry by event and entry ID

    UC->>UC: Compare participant with actor before checking status
    alt Entry missing or owned by another participant
        UC->>DB: ROLLBACK
        API-->>P: 404 Not Found
    else Owned entry is WAITING
        UC->>DB: Update status to WITHDRAWN
        UC->>DB: COMMIT
        API-->>P: 204 No Content
    else Owned entry is terminal
        UC->>DB: ROLLBACK
        UC-->>API: Business rejection
        API-->>P: 409 Conflict
    end
```

Withdrawal preserves the historical entry and does not modify
confirmed registration capacity.

## Registration Cancellation and Automatic Promotion

```mermaid
sequenceDiagram
    autonumber

    actor P as Participant
    participant API as RegistrationController
    participant UC as CancelRegistrationService
    participant PROM as WaitlistPromotionService
    participant DB as PostgreSQL

    P->>API: DELETE /events/{eventId}/registrations/{registrationId}
    API->>UC: Execute cancellation with actor UUID
    UC->>DB: BEGIN
    UC->>DB: Lock event FOR UPDATE
    UC->>DB: Find registration by event and registration ID
    break Missing or owned by another participant
        UC->>DB: ROLLBACK
        API-->>P: 404 Not Found
    end
    UC->>UC: Validate cancellation
    UC->>DB: Update registration to CANCELLED
    UC->>PROM: Promote next eligible participant

    Note over PROM,DB: Same transaction and event lock

    PROM->>PROM: Verify event eligibility
    PROM->>DB: Verify available capacity

    alt Promotion applicable
        PROM->>DB: Select oldest WAITING entry
        DB-->>PROM: Waitlist candidate
        PROM->>DB: Verify no confirmed registration
        PROM->>DB: Insert CONFIRMED registration
        PROM->>DB: Update entry to PROMOTED
    else No applicable promotion
        PROM-->>UC: No promotion performed
    end

    PROM-->>UC: Complete promotion workflow
    UC->>DB: COMMIT
    UC-->>API: Cancellation completed
    API-->>P: 204 No Content
```

If promotion fails, registration cancellation and all promotion
changes must roll back together.

The sequence above shows ownership rejection and successful cancellation paths.
Business rule violations and unexpected failures terminate the
transaction without partial persistence.

## Event Cancellation

```mermaid
sequenceDiagram
    autonumber

    actor O as API Client
    participant API as EventController
    participant UC as CancelEventService
    participant INV as ParticipationInvalidationAdapter
    participant DB as PostgreSQL

    O->>API: POST /events/{eventId}/cancel
    API->>UC: Execute event cancellation with actor UUID
    UC->>DB: BEGIN
    UC->>DB: Lock event FOR UPDATE
    break Actor differs from locked event organizer
        UC->>DB: ROLLBACK
        API-->>O: 403 Forbidden
    end
    UC->>UC: Validate OPEN state
    UC->>DB: Update event to CANCELLED
    UC->>INV: Invalidate active participation

    INV->>DB: Cancel all CONFIRMED registrations
    INV->>DB: Invalidate all WAITING entries

    Note over UC,DB: No waitlist promotion is triggered

    alt All operations succeed
        UC->>DB: COMMIT
        UC-->>API: Cancellation completed
        API-->>O: 204 No Content
    else Transaction failure
        UC->>DB: ROLLBACK
        UC-->>API: Unexpected failure
    end
```

Previously terminal registration and waitlist states are
preserved.

All database transaction boundaries shown in these diagrams
are managed by infrastructure configuration rather than
directly by application services.

API paths are abbreviated for readability. The deployed
endpoints use the /api/v1 prefix.

## Related Documentation

- [Business Rules](../../domain/business-rules.md)
- [ADR-0004 — Adopt Transactional Waitlist Promotion](../ADR/0004-adopt-transactional-waitlist-promotion.md)
- [Back to Architecture Overview](../overview.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
