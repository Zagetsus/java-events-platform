<sub>THE WOLF · JAVA EVENTS PLATFORM</sub>

# Integration Event Contracts

The platform records seven integration event types in the PostgreSQL
transactional outbox. These contracts describe committed messages.
The optional relay publishes them to `events.integration` by default.
The optional notification consumer accepts all seven version 1 contracts.

## Kafka Record

The UTF-8 string key is the business event UUID. The UTF-8 JSON value
contains exactly six fields. The following example shows a cancellation.

```json
{
  "id": "f6202452-1e89-46b1-b62c-fc7093cf3fb5",
  "eventId": "c35c4663-2f00-4b1d-979a-9b62e410b69e",
  "type": "event.cancelled",
  "version": 1,
  "occurredAt": "2026-12-30T12:00:00.123456Z",
  "payload": {
    "organizerId": "e65fada9-2049-494d-a0ec-7ff68938d50d"
  }
}
```

The relay maps the persisted occurrence time to ISO 8601 UTC and embeds
the JSON object directly. Retries preserve the message ID and contents.
Delivery is at least once. Deduplicate by `id` across retries, including
late duplicates. A stable partition count preserves key routing.

## Envelope

Each row in `outbox_messages` represents one message. The combination
of `event_type` and `event_version` identifies its payload contract.

| Column | Type | Meaning |
|--------|------|---------|
| `id` | UUID | Unique message identifier. Use this to recognize a redelivery. |
| `event_id` | UUID | Business event shared by related registrations and waitlist entries. |
| `event_type` | Text | Lifecycle occurrence listed below. |
| `event_version` | Integer | Positive contract version. All current contracts use `1`. |
| `occurred_at` | Timestamp with time zone | Time of the business operation, supplied by the application clock. |
| `payload` | JSONB | Event-specific JSON object. |

The database assigns `outbox_sequence` for deterministic selection.
Sequence values may have gaps and do not establish global commit order.
The database also supplies `created_at`. The relay sets `published_at`
after acknowledgment. Sequence, publication and retry metadata stay
in PostgreSQL and are excluded from the wire contract.

All payload fields below are required and non-null. UUIDs are JSON strings.
Field order has no significance. Incompatible changes require a new version
of the affected event type. Consumers should tolerate additional optional
fields and distinguish versions explicitly.

The outbox adapter assigns versions per event type. Its immutable
payload records use explicit JSON names and a dedicated mapper. The
workflow tests verify all seven payloads even when the HTTP mapper
uses snake case.

## Version 1

Each successful operation records one message of the indicated type.
A cancellation that promotes a waiting participant records two messages
in the same transaction. Rejected operations and rolled-back transactions
leave no new messages.

### `event.created`

Creating an open event records its organizer, title, start time and capacity.
For new events, `startsAt` matches the persisted instant. Sub-microsecond
digits are discarded before validation. A supplied fraction of
`.123456789Z` becomes `.123456Z`. Existing version 1 rows retain their
original titles and timestamp strings.

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `organizerId` | String (UUID) | Event organizer |
| `title` | String | Trimmed, non-blank title of up to 255 Unicode code points for new events |
| `startsAt` | String (ISO 8601 UTC) | Scheduled start time |
| `capacity` | Integer | Maximum number of confirmed registrations |

### `event.cancelled`

Cancelling an open event records **one message for the entire event**.
All confirmed registrations become cancelled and all waiting entries
become invalidated. Terminal participation records remain unchanged.
There are no individual cancellation, invalidation or promotion messages.
Consumers tracking participation must apply this transition by `event_id`.

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `organizerId` | String (UUID) | Event organizer |

### `registration.confirmed`

Direct registration before the event starts records a newly confirmed registration. Consumers
tracking all confirmations must also handle `waitlist.promoted`.

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `registrationId` | String (UUID) | New registration |
| `participantId` | String (UUID) | Registered participant |

### `registration.cancelled`

Cancelling an individual confirmed registration records the original
registration and participant. If nobody is promoted, this is the only
message for the operation.

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `registrationId` | String (UUID) | Cancelled registration |
| `participantId` | String (UUID) | Participant who released the spot |

### `waitlist.joined`

Explicit enrollment before the event starts records a new waiting entry. A rejected registration
does not automatically enroll a participant. Rejoining creates a new entry.

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `waitlistEntryId` | String (UUID) | New waitlist entry |
| `participantId` | String (UUID) | Waiting participant |

### `waitlist.withdrawn`

Withdrawing a waiting entry records the participant's departure from
the queue. Event cancellation follows the separate bulk transition above.

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `waitlistEntryId` | String (UUID) | Withdrawn entry |
| `participantId` | String (UUID) | Participant who withdrew |

### `waitlist.promoted`

Automatic promotion confirms the oldest eligible waiting participant.
The application appends `registration.cancelled` first, then
`waitlist.promoted` with a distinct message ID and the same `occurred_at`.
The promotion represents both the entry transition and the new confirmed
registration. **No additional `registration.confirmed` is emitted.**

| Field | JSON type | Meaning |
|-------|-----------|---------|
| `waitlistEntryId` | String (UUID) | Promoted entry |
| `registrationId` | String (UUID) | New confirmed registration for the promoted participant |
| `participantId` | String (UUID) | Promoted participant |

## Notification Policy

Every valid message is claimed by its envelope `id`. Repeated delivery
of that UUID has no additional database effect. The listener validates
the key against `eventId`, the envelope fields, the version and each
required payload field before claiming a message. Additional fields are
ignored. Historical creation payloads remain readable.

| Type | Persisted notification | Recipient field |
|------|------------------------|-----------------|
| `event.created` | Inbox only, intentionally ignored | None |
| `event.cancelled` | `EVENT_CANCELLED` | `organizerId` |
| `registration.confirmed` | `REGISTRATION_CONFIRMED` | `participantId` |
| `registration.cancelled` | `REGISTRATION_CANCELLED` | `participantId` |
| `waitlist.joined` | `WAITLIST_JOINED` | `participantId` |
| `waitlist.withdrawn` | `WAITLIST_WITHDRAWN` | `participantId` |
| `waitlist.promoted` | `WAITLIST_PROMOTED` | `participantId` |

A promotion creates one promotion notification. Event cancellation
reaches only the organizer. The consumer never queries current business
state for other recipients. These rows record intent only. External
email, SMS and push delivery are outside the workflow.

## Related Documentation

- [Business Rules](../domain/business-rules.md)
- [ADR-0006 — Adopt Transactional Outbox Pattern](../architecture/ADR/0006-adopt-transactional-outbox-pattern.md)
- [Messaging Infrastructure](../operations/messaging.md)

---

<sub>THE WOLF · BUILD • LEARN • EVOLVE</sub>
