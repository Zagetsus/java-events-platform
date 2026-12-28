package io.github.zagetsus.events.registration.domain.model;

import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RegistrationTest {

    private static final Instant NOW =
            Instant.parse("2030-06-14T14:00:00Z");

    private static final Instant EVENT_STARTS_AT =
            Instant.parse("2030-06-15T14:00:00Z");

    @Test
    void shouldCreateConfirmedRegistration() {
        var id = UUID.randomUUID();
        var eventId = UUID.randomUUID();
        var participantId = UUID.randomUUID();

        var registration = Registration.confirm(
                id, eventId, participantId, NOW
        );

        assertEquals(id, registration.getId());
        assertEquals(eventId, registration.getEventId());
        assertEquals(participantId, registration.getParticipantId());
        assertEquals(NOW, registration.getRegisteredAt());
        assertEquals(
                RegistrationStatus.CONFIRMED,
                registration.getStatus()
        );
    }

    @Test
    void shouldRejectNullRegistrationId() {
        assertThrows(
                InvalidRegistrationException.class,
                () -> Registration.confirm(
                        null, UUID.randomUUID(), UUID.randomUUID(), NOW
                )
        );
    }

    @Test
    void shouldRejectNullEventId() {
        assertThrows(
                InvalidRegistrationException.class,
                () -> Registration.confirm(
                        UUID.randomUUID(), null, UUID.randomUUID(), NOW
                )
        );
    }

    @Test
    void shouldRejectNullParticipantId() {
        assertThrows(
                InvalidRegistrationException.class,
                () -> Registration.confirm(
                        UUID.randomUUID(), UUID.randomUUID(), null, NOW
                )
        );
    }

    @Test
    void shouldRejectNullRegistrationTimestamp() {
        assertThrows(
                InvalidRegistrationException.class,
                () -> Registration.confirm(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        null
                )
        );
    }

    @Test
    void shouldCancelRegistrationBeforeEventStarts() {
        var registration = confirmedRegistration();

        registration.cancel(EVENT_STARTS_AT, NOW);

        assertEquals(
                RegistrationStatus.CANCELLED,
                registration.getStatus()
        );
    }

    @Test
    void shouldRejectCancellationAtEventStart() {
        var registration = confirmedRegistration();

        assertThrows(
                InvalidRegistrationException.class,
                () -> registration.cancel(
                        EVENT_STARTS_AT, EVENT_STARTS_AT
                )
        );

        assertEquals(
                RegistrationStatus.CONFIRMED,
                registration.getStatus()
        );
    }

    @Test
    void shouldRejectCancellationAfterEventStarts() {
        var registration = confirmedRegistration();

        assertThrows(
                InvalidRegistrationException.class,
                () -> registration.cancel(
                        EVENT_STARTS_AT,
                        EVENT_STARTS_AT.plusSeconds(1)
                )
        );

        assertEquals(
                RegistrationStatus.CONFIRMED,
                registration.getStatus()
        );
    }

    @Test
    void shouldRejectCancellationOfAlreadyCancelledRegistration() {
        var registration = confirmedRegistration();

        registration.cancel(EVENT_STARTS_AT, NOW);

        assertThrows(
                InvalidRegistrationException.class,
                () -> registration.cancel(EVENT_STARTS_AT, NOW)
        );

        assertEquals(
                RegistrationStatus.CANCELLED,
                registration.getStatus()
        );
    }

    @Test
    void shouldRejectNullEventStartDateOnCancellation() {
        var registration = confirmedRegistration();

        assertThrows(
                InvalidRegistrationException.class,
                () -> registration.cancel(null, NOW)
        );
    }

    @Test
    void shouldRejectNullCurrentTimestampOnCancellation() {
        var registration = confirmedRegistration();

        assertThrows(
                InvalidRegistrationException.class,
                () -> registration.cancel(EVENT_STARTS_AT, null)
        );
    }

    private Registration confirmedRegistration() {
        return Registration.confirm(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                NOW
        );
    }
}