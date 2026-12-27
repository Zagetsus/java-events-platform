package io.github.zagetsus.events.event.application.usecase;

import io.github.zagetsus.events.event.application.exception.EventNotFoundException;
import io.github.zagetsus.events.event.application.model.EventDetails;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.domain.model.EventStatus;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GetEventServiceTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID ORGANIZER_ID = UUID.randomUUID();

    private final EventQueryRepository eventQueryRepository =
            mock(EventQueryRepository.class);

    private final GetEventService service =
            new GetEventService(eventQueryRepository);

    @Test
    void shouldReturnEventWhenFound() {
        var expected = new EventDetails(
                EVENT_ID,
                ORGANIZER_ID,
                "Software Architecture Conference",
                Instant.parse("2027-01-15T19:00:00Z"),
                100,
                EventStatus.OPEN
        );

        when(eventQueryRepository.findById(EVENT_ID))
                .thenReturn(Optional.of(expected));

        var result = service.execute(EVENT_ID);

        assertEquals(expected, result);

        verify(eventQueryRepository).findById(EVENT_ID);
    }

    @Test
    void shouldThrowExceptionWhenEventDoesNotExist() {
        when(eventQueryRepository.findById(EVENT_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                EventNotFoundException.class,
                () -> service.execute(EVENT_ID)
        );

        verify(eventQueryRepository).findById(EVENT_ID);
    }

    @Test
    void shouldRejectNullEventId() {
        assertThrows(
                NullPointerException.class,
                () -> service.execute(null)
        );

        verifyNoInteractions(eventQueryRepository);
    }
}