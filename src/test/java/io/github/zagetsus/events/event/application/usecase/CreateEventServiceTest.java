package io.github.zagetsus.events.event.application.usecase;

import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.event.domain.model.EventStatus;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreateEventServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-27T12:00:00Z");

    private static final Instant STARTS_AT =
            Instant.parse("2027-01-15T19:00:00Z");

    private static final UUID ORGANIZER_ID = UUID.randomUUID();

    private final EventRepository eventRepository =
            mock(EventRepository.class);

    private final Clock clock =
            Clock.fixed(NOW, ZoneOffset.UTC);

    private final CreateEventService service =
            new CreateEventService(eventRepository, clock);

    @Test
    void shouldCreateAndPersistEvent() {
        var command = new CreateEventCommand(
                ORGANIZER_ID,
                "Software Architecture Conference",
                STARTS_AT,
                100
        );

        var eventId = service.execute(command);

        var captor = ArgumentCaptor.forClass(Event.class);

        verify(eventRepository).save(captor.capture());

        var event = captor.getValue();

        assertAll(
                () -> assertEquals(eventId, event.getId()),
                () -> assertEquals(ORGANIZER_ID, event.getOrganizerId()),
                () -> assertEquals(command.title(), event.getTitle()),
                () -> assertEquals(STARTS_AT, event.getStartsAt()),
                () -> assertEquals(100, event.getCapacity()),
                () -> assertEquals(EventStatus.OPEN, event.getStatus())
        );
    }

    @Test
    void shouldNotPersistEventWithInvalidCapacity() {
        var command = new CreateEventCommand(
                ORGANIZER_ID,
                "Conference",
                STARTS_AT,
                0
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.execute(command)
        );

        verifyNoInteractions(eventRepository);
    }

    @Test
    void shouldNotPersistEventWithInvalidStartDate() {
        var command = new CreateEventCommand(
                ORGANIZER_ID,
                "Conference",
                NOW.minusSeconds(1),
                100
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.execute(command)
        );

        verifyNoInteractions(eventRepository);
    }
}