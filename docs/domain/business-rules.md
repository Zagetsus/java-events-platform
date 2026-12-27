
# Business Rules

## Event Management

- BR-001: Only the event organizer can manage their event.
- BR-002: An event must have a positive maximum capacity.
- BR-003: An event must have a start date in the future when created.
- BR-004: Only open events can accept new registrations.
- BR-005: Cancelled events cannot be reopened.
- BR-016: An event must have a non-blank title.
- BR-017: Newly created events are initially open for registrations.

## Registration

- BR-006: A participant cannot have more than one active registration for the same event.
- BR-007: The number of confirmed registrations must never exceed the event capacity.
- BR-008: A registration can be cancelled before the event starts.
- BR-009: Cancelling a confirmed registration releases one available spot.

## Waitlist

- BR-010: Participants attempting to register for a full event are placed on the waitlist.
- BR-011: Waitlist entries follow a first-in, first-out (FIFO) ordering.
- BR-012: When a spot becomes available, the next eligible participant is automatically promoted.
- BR-013: Participants can withdraw from the waitlist before being promoted.
- BR-014: A participant cannot have both a confirmed registration and an active waitlist entry for the same event.

## Event Cancellation

- BR-015: Cancelling an event invalidates all active registrations and waitlist entries.

## Domain Invariants

- Confirmed registrations must never exceed event capacity, including under concurrent requests.
- A participant must never occupy multiple spots in the same event.
- A cancelled event must not accept registrations or waitlist promotions.

