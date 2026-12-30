package io.github.zagetsus.events.event.infrastructure.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.model.EventDetails;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import java.time.Instant;
import java.time.OffsetDateTime;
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
class PostgresEventRepositoryTest {

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventQueryRepository eventQueryRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void shouldPersistEvent() {
        var event = createEvent();

        eventRepository.save(event);

        var persisted = jdbcClient
                .sql("""
                SELECT id,
                       organizer_id,
                       title,
                       starts_at,
                       capacity,
                       status
                FROM events
                WHERE id = :id
                """)
                .param("id", event.getId())
                .query((rs, _) -> new EventRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organizer_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
                        rs.getInt("capacity"),
                        rs.getString("status")))
                .single();

        assertAll(
                () -> assertEquals(event.getId(), persisted.id()),
                () -> assertEquals(event.getOrganizerId(), persisted.organizerId()),
                () -> assertEquals(event.getTitle(), persisted.title()),
                () -> assertEquals(event.getStartsAt(), persisted.startsAt()),
                () -> assertEquals(event.getCapacity(), persisted.capacity()),
                () -> assertEquals(event.getStatus().name(), persisted.status()));
    }

    @Test
    void shouldEnforceUnicodeTitleLengthForDirectDatabaseWrites() {
        var event = createEvent();
        eventRepository.save(event);
        var update = "UPDATE events SET title = ? WHERE id = ?";
        var title = "🐺".repeat(255);

        assertEquals(1, jdbcClient.sql(update).param(title).param(event.getId()).update());
        assertEquals(
                title,
                eventQueryRepository.findById(event.getId()).orElseThrow().title());
        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcClient
                        .sql(update)
                        .param(title + "a")
                        .param(event.getId())
                        .update());
    }

    @Test
    void shouldRejectDuplicateEventId() {
        var event = createEvent();

        eventRepository.save(event);

        assertThrows(DuplicateKeyException.class, () -> eventRepository.save(event));
    }

    @Test
    void shouldFindEventById() {
        var event = createEvent();

        eventRepository.save(event);

        var expected = new EventDetails(
                event.getId(),
                event.getOrganizerId(),
                event.getTitle(),
                event.getStartsAt(),
                event.getCapacity(),
                event.getStatus());

        var result = eventQueryRepository.findById(event.getId());

        assertTrue(result.isPresent());
        assertEquals(expected, result.orElseThrow());
    }

    @Test
    void shouldReturnEmptyWhenEventDoesNotExist() {
        var result = eventQueryRepository.findById(UUID.randomUUID());

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldFindPastEvent() {
        var event = Event.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Past Conference",
                Instant.parse("2020-02-01T12:00:00Z"),
                100,
                Instant.parse("2020-01-01T12:00:00Z"));

        eventRepository.save(event);

        var result = eventQueryRepository.findById(event.getId());

        assertTrue(result.isPresent());
        assertEquals(event.getStartsAt(), result.orElseThrow().startsAt());
    }

    private Event createEvent() {
        return Event.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Software Architecture Conference",
                Instant.parse("2027-01-15T19:00:00Z"),
                100,
                Instant.parse("2026-12-27T12:00:00Z"));
    }

    private record EventRow(UUID id, UUID organizerId, String title, Instant startsAt, int capacity, String status) {}
}
