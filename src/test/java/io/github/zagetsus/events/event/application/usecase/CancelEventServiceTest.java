package io.github.zagetsus.events.event.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException;
import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException.Reason;
import io.github.zagetsus.events.event.application.port.in.CancelEventCommand;
import io.github.zagetsus.events.event.application.port.out.EventCancellationRepository;
import io.github.zagetsus.events.event.application.port.out.EventLifecycleEvents;
import io.github.zagetsus.events.event.application.port.out.EventParticipationInvalidator;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.event.domain.model.EventStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CancelEventServiceTest {

    private final EventCancellationRepository eventRepository = mock(EventCancellationRepository.class);

    private final EventParticipationInvalidator participationInvalidator = mock(EventParticipationInvalidator.class);

    private final EventLifecycleEvents lifecycleEvents = mock(EventLifecycleEvents.class);

    private final UUID eventId = UUID.randomUUID();
    private final UUID organizerId = UUID.randomUUID();

    private final Instant now = Instant.parse("2026-12-29T12:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    private final CancelEventService service =
            new CancelEventService(eventRepository, participationInvalidator, clock, lifecycleEvents);

    @Test
    void shouldCancelEventAndInvalidateParticipation() {
        var event = Event.create(eventId, organizerId, "Test event", now.plusSeconds(3600), 10, now);

        when(eventRepository.lockById(eventId)).thenReturn(Optional.of(event));

        service.execute(new CancelEventCommand(eventId, organizerId));

        assertEquals(EventStatus.CANCELLED, event.getStatus());

        var ordered = inOrder(eventRepository, participationInvalidator);

        ordered.verify(eventRepository).lockById(eventId);
        ordered.verify(eventRepository).updateStatus(event);
        ordered.verify(participationInvalidator).invalidate(eventId);
    }

    @Test
    void shouldRejectCancellationWhenEventDoesNotExist() {
        when(eventRepository.lockById(eventId)).thenReturn(Optional.empty());

        var exception = assertThrows(
                EventCancellationRejectedException.class,
                () -> service.execute(new CancelEventCommand(eventId, organizerId)));

        assertEquals(Reason.EVENT_NOT_FOUND, exception.getReason());

        verify(eventRepository, never()).updateStatus(any());

        verifyNoInteractions(participationInvalidator);
    }

    @ParameterizedTest
    @EnumSource(
            value = EventStatus.class,
            names = {"CANCELLED", "COMPLETED"})
    void shouldRejectCancellationOfNonOpenEvent(EventStatus status) {
        var event = Event.rehydrate(eventId, organizerId, "Test event", now.plusSeconds(3600), 10, status);

        when(eventRepository.lockById(eventId)).thenReturn(Optional.of(event));

        var exception = assertThrows(
                EventCancellationRejectedException.class,
                () -> service.execute(new CancelEventCommand(eventId, organizerId)));

        assertEquals(Reason.CANCELLATION_NOT_ALLOWED, exception.getReason());

        assertEquals(status, event.getStatus());

        verify(eventRepository, never()).updateStatus(any());

        verifyNoInteractions(participationInvalidator);
    }

    @ParameterizedTest
    @EnumSource(EventStatus.class)
    void shouldCheckOrganizerBeforeAnyTransition(EventStatus status) {
        var event = Event.rehydrate(eventId, organizerId, "Owned event", now.plusSeconds(3600), 1, status);
        when(eventRepository.lockById(eventId)).thenReturn(Optional.of(event));

        var rejected = assertThrows(
                EventCancellationRejectedException.class,
                () -> service.execute(new CancelEventCommand(eventId, UUID.randomUUID())));

        assertEquals(Reason.NOT_OWNER, rejected.getReason());
        assertEquals(status, event.getStatus());
        verify(eventRepository, never()).updateStatus(any());
        verifyNoInteractions(participationInvalidator, lifecycleEvents);
    }

    @Test
    void shouldRejectInvalidCommand() {
        assertThrows(InvalidEventException.class, () -> service.execute(null));

        assertThrows(InvalidEventException.class, () -> service.execute(new CancelEventCommand(null, organizerId)));

        verifyNoInteractions(eventRepository, participationInvalidator);
    }
}
