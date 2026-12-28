package io.github.zagetsus.events.registration.domain.model;

import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;

import java.time.Instant;
import java.util.UUID;

public class Registration {

    private final UUID id;
    private final UUID eventId;
    private final UUID participantId;
    private final Instant registeredAt;

    private RegistrationStatus status;

    private Registration(
            UUID id,
            UUID eventId,
            UUID participantId,
            Instant registeredAt
    ) {
        this.id = id;
        this.eventId = eventId;
        this.participantId = participantId;
        this.registeredAt = registeredAt;
        this.status = RegistrationStatus.CONFIRMED;
    }

    public static Registration confirm(
            UUID id,
            UUID eventId,
            UUID participantId,
            Instant now
    ) {
        if (id == null) {
            throw new InvalidRegistrationException(
                    "Registration ID is required"
            );
        }

        if (eventId == null) {
            throw new InvalidRegistrationException(
                    "Event ID is required"
            );
        }

        if (participantId == null) {
            throw new InvalidRegistrationException(
                    "Participant ID is required"
            );
        }

        if (now == null) {
            throw new InvalidRegistrationException(
                    "Registration timestamp is required"
            );
        }

        return new Registration(id, eventId, participantId, now);
    }

    public void cancel(Instant eventStartsAt, Instant now) {
        if (eventStartsAt == null || now == null) {
            throw new InvalidRegistrationException(
                    "Event start date and current timestamp are required"
            );
        }

        if (status != RegistrationStatus.CONFIRMED) {
            throw new InvalidRegistrationException(
                    "Only confirmed registrations can be cancelled"
            );
        }

        if (!now.isBefore(eventStartsAt)) {
            throw new InvalidRegistrationException(
                    "Registration can only be cancelled before the event starts"
            );
        }

        this.status = RegistrationStatus.CANCELLED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getParticipantId() {
        return participantId;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public RegistrationStatus getStatus() {
        return status;
    }
}