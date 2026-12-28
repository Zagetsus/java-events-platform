package io.github.zagetsus.events.registration.infrastructure.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.model.Registration;
import io.github.zagetsus.events.registration.domain.model.RegistrationStatus;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class PostgresRegistrationRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final Instant STARTS_AT = Instant.parse("2027-01-15T14:00:00Z");

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void shouldPersistRegistration() {
        var event = persistEvent();
        var registration = createRegistration(event.getId(), UUID.randomUUID());

        registrationRepository.save(registration);

        var persisted = jdbcClient
                .sql("""
                SELECT event_id, participant_id, registered_at, status
                FROM registrations
                WHERE id = :id
                """)
                .param("id", registration.getId())
                .query((rs, _) -> new RegistrationRow(
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("participant_id", UUID.class),
                        rs.getObject("registered_at", OffsetDateTime.class).toInstant(),
                        RegistrationStatus.valueOf(rs.getString("status"))))
                .single();

        assertEquals(registration.getEventId(), persisted.eventId());
        assertEquals(registration.getParticipantId(), persisted.participantId());
        assertEquals(registration.getRegisteredAt(), persisted.registeredAt());
        assertEquals(RegistrationStatus.CONFIRMED, persisted.status());
    }

    @Test
    void shouldFindConfirmedRegistration() {
        var event = persistEvent();
        var participantId = UUID.randomUUID();

        registrationRepository.save(createRegistration(event.getId(), participantId));

        assertTrue(registrationRepository.existsConfirmedRegistration(event.getId(), participantId));
    }

    @Test
    void shouldNotFindCancelledRegistration() {
        var event = persistEvent();
        var participantId = UUID.randomUUID();
        var registration = createRegistration(event.getId(), participantId);

        registration.cancel(STARTS_AT, NOW.plusSeconds(60));

        registrationRepository.save(registration);

        assertFalse(registrationRepository.existsConfirmedRegistration(event.getId(), participantId));

        assertEquals(0L, registrationRepository.countConfirmedRegistrations(event.getId()));
    }

    @Test
    void shouldCountOnlyConfirmedRegistrationsForGivenEvent() {
        var event = persistEvent();
        var anotherEvent = persistEvent();

        registrationRepository.save(createRegistration(event.getId(), UUID.randomUUID()));
        registrationRepository.save(createRegistration(event.getId(), UUID.randomUUID()));

        var cancelled = createRegistration(event.getId(), UUID.randomUUID());
        cancelled.cancel(STARTS_AT, NOW.plusSeconds(60));

        registrationRepository.save(cancelled);
        registrationRepository.save(createRegistration(anotherEvent.getId(), UUID.randomUUID()));

        assertEquals(2L, registrationRepository.countConfirmedRegistrations(event.getId()));
        assertEquals(1L, registrationRepository.countConfirmedRegistrations(anotherEvent.getId()));
    }

    @Test
    void shouldRejectDuplicateConfirmedRegistration() {
        var event = persistEvent();
        var participantId = UUID.randomUUID();

        registrationRepository.save(createRegistration(event.getId(), participantId));

        var duplicate = createRegistration(event.getId(), participantId);

        assertThrows(DuplicateKeyException.class, () -> registrationRepository.save(duplicate));
    }

    @Test
    void shouldAllowNewRegistrationAfterCancellation() {
        var event = persistEvent();
        var participantId = UUID.randomUUID();

        var cancelled = createRegistration(event.getId(), participantId);
        cancelled.cancel(STARTS_AT, NOW.plusSeconds(60));

        registrationRepository.save(cancelled);
        registrationRepository.save(createRegistration(event.getId(), participantId));

        assertTrue(registrationRepository.existsConfirmedRegistration(event.getId(), participantId));

        assertEquals(1L, registrationRepository.countConfirmedRegistrations(event.getId()));
    }

    @Test
    void shouldRejectRegistrationForUnknownEvent() {
        var registration = createRegistration(UUID.randomUUID(), UUID.randomUUID());

        assertThrows(DataIntegrityViolationException.class, () -> registrationRepository.save(registration));
    }

    @Test
    void shouldRejectInvalidRegistrationStatus() {
        var event = persistEvent();

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcClient
                        .sql("""
                INSERT INTO registrations (
                    id, event_id, participant_id, registered_at, status
                )
                VALUES (
                    :id, :eventId, :participantId, :registeredAt, :status
                )
                """)
                        .param("id", UUID.randomUUID())
                        .param("eventId", event.getId())
                        .param("participantId", UUID.randomUUID())
                        .param("registeredAt", OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC))
                        .param("status", "INVALID")
                        .update());
    }

    private Event persistEvent() {
        var event =
                Event.create(UUID.randomUUID(), UUID.randomUUID(), "Java Engineering Conference", STARTS_AT, 10, NOW);

        eventRepository.save(event);

        return event;
    }

    private Registration createRegistration(UUID eventId, UUID participantId) {
        return Registration.confirm(UUID.randomUUID(), eventId, participantId, NOW);
    }

    private record RegistrationRow(UUID eventId, UUID participantId, Instant registeredAt, RegistrationStatus status) {}
}
