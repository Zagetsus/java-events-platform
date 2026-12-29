package io.github.zagetsus.events.waitlist.domain.model;

import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import java.time.Instant;
import java.util.UUID;

public class WaitlistEntry {

    private final UUID id;
    private final UUID eventId;
    private final UUID participantId;
    private final Instant joinedAt;

    private WaitlistStatus status;

    private WaitlistEntry(UUID id, UUID eventId, UUID participantId, Instant joinedAt, WaitlistStatus status) {

        if (id == null) {
            throw new InvalidWaitlistEntryException("Waitlist entry ID is required");
        }

        if (eventId == null) {
            throw new InvalidWaitlistEntryException("Event ID is required");
        }

        if (participantId == null) {
            throw new InvalidWaitlistEntryException("Participant ID is required");
        }

        if (joinedAt == null) {
            throw new InvalidWaitlistEntryException("Join timestamp is required");
        }

        if (status == null) {
            throw new InvalidWaitlistEntryException("Waitlist status is required");
        }

        this.id = id;
        this.eventId = eventId;
        this.participantId = participantId;
        this.joinedAt = joinedAt;
        this.status = status;
    }

    public static WaitlistEntry join(UUID eventId, UUID participantId, Instant joinedAt) {

        return new WaitlistEntry(UUID.randomUUID(), eventId, participantId, joinedAt, WaitlistStatus.WAITING);
    }

    public static WaitlistEntry rehydrate(
            UUID id, UUID eventId, UUID participantId, Instant joinedAt, WaitlistStatus status) {

        return new WaitlistEntry(id, eventId, participantId, joinedAt, status);
    }

    public void promote() {
        transitionTo(WaitlistStatus.PROMOTED);
    }

    public void withdraw() {
        transitionTo(WaitlistStatus.WITHDRAWN);
    }

    public void invalidate() {
        transitionTo(WaitlistStatus.INVALIDATED);
    }

    private void transitionTo(WaitlistStatus targetStatus) {
        if (!isWaiting()) {
            throw new InvalidWaitlistEntryException(
                    "Cannot transition waitlist entry from " + status + " to " + targetStatus);
        }

        this.status = targetStatus;
    }

    public boolean isWaiting() {
        return status == WaitlistStatus.WAITING;
    }

    public UUID id() {
        return id;
    }

    public UUID eventId() {
        return eventId;
    }

    public UUID participantId() {
        return participantId;
    }

    public Instant joinedAt() {
        return joinedAt;
    }

    public WaitlistStatus status() {
        return status;
    }
}
