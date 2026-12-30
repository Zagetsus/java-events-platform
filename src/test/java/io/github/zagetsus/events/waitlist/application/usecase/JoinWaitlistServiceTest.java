package io.github.zagetsus.events.waitlist.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException.Reason;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistEvent;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistLifecycleEvents;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistParticipationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class JoinWaitlistServiceTest {

    private final WaitlistParticipationRepository participationRepository = mock(WaitlistParticipationRepository.class);

    private final WaitlistRepository waitlistRepository = mock(WaitlistRepository.class);

    private final Instant startsAt = Instant.parse("2026-12-29T12:00:00Z");
    private final Instant now = startsAt.minusNanos(1);

    private final Clock clock = spy(Clock.fixed(now, ZoneOffset.UTC));

    private final WaitlistLifecycleEvents lifecycleEvents = mock(WaitlistLifecycleEvents.class);

    private final JoinWaitlistService service =
            new JoinWaitlistService(participationRepository, waitlistRepository, clock, lifecycleEvents);

    private final UUID eventId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();

    @Test
    void shouldJoinWaitlistOneNanosecondBeforeStartWhenEventIsFull() {
        mockOpenEvent();

        when(participationRepository.countConfirmedRegistrations(eventId)).thenReturn(10L);

        var id = service.execute(new JoinWaitlistCommand(eventId, participantId));

        var captor = ArgumentCaptor.forClass(WaitlistEntry.class);

        var order = inOrder(participationRepository, clock, waitlistRepository);
        order.verify(participationRepository).lockById(eventId);
        order.verify(clock).instant();
        order.verify(waitlistRepository).save(captor.capture());

        var entry = captor.getValue();

        assertEquals(id, entry.id());
        assertEquals(eventId, entry.eventId());
        assertEquals(participantId, entry.participantId());
        assertEquals(now, entry.joinedAt());
        assertEquals(WaitlistStatus.WAITING, entry.status());
    }

    @Test
    void shouldRejectWhenEventDoesNotExist() {
        when(participationRepository.lockById(eventId)).thenReturn(Optional.empty());

        assertRejected(Reason.EVENT_NOT_FOUND);
    }

    @Test
    void shouldRejectWhenEventIsNotOpen() {
        when(participationRepository.lockById(eventId))
                .thenReturn(Optional.of(new WaitlistEvent(eventId, 10, false, startsAt)));

        assertRejected(Reason.EVENT_NOT_OPEN);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1})
    void shouldRejectEnrollmentAtAndAfterStart(long elapsedNanos) {
        doReturn(startsAt.plusNanos(elapsedNanos)).when(clock).instant();
        mockOpenEvent();

        assertRejected(Reason.EVENT_ALREADY_STARTED);
        verifyNoInteractions(waitlistRepository, lifecycleEvents);
    }

    @Test
    void shouldRejectParticipantWithConfirmedRegistration() {
        mockOpenEvent();

        when(participationRepository.existsConfirmedRegistration(eventId, participantId))
                .thenReturn(true);

        assertRejected(Reason.DUPLICATE_REGISTRATION);
    }

    @Test
    void shouldRejectDuplicateWaitingEntry() {
        mockOpenEvent();

        when(waitlistRepository.existsWaitingEntry(eventId, participantId)).thenReturn(true);

        assertRejected(Reason.DUPLICATE_WAITLIST_ENTRY);
    }

    @Test
    void shouldRejectWhenCapacityIsAvailable() {
        mockOpenEvent();

        when(participationRepository.countConfirmedRegistrations(eventId)).thenReturn(9L);

        assertRejected(Reason.CAPACITY_AVAILABLE);
    }

    @Test
    void shouldRejectInvalidCommand() {
        assertThrows(InvalidWaitlistEntryException.class, () -> service.execute(null));

        assertThrows(
                InvalidWaitlistEntryException.class,
                () -> service.execute(new JoinWaitlistCommand(null, participantId)));

        assertThrows(
                InvalidWaitlistEntryException.class, () -> service.execute(new JoinWaitlistCommand(eventId, null)));

        verify(waitlistRepository, never()).save(any());
    }

    private void mockOpenEvent() {
        when(participationRepository.lockById(eventId))
                .thenReturn(Optional.of(new WaitlistEvent(eventId, 10, true, startsAt)));
    }

    private void assertRejected(Reason reason) {
        var exception = assertThrows(
                WaitlistRejectedException.class,
                () -> service.execute(new JoinWaitlistCommand(eventId, participantId)));

        assertEquals(reason, exception.getReason());

        verify(waitlistRepository, never()).save(any());
    }
}
