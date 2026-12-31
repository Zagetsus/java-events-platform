package io.github.zagetsus.events.waitlist.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException.Reason;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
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

class WithdrawWaitlistServiceTest {

    private final WaitlistParticipationRepository participationRepository = mock(WaitlistParticipationRepository.class);

    private final WaitlistRepository waitlistRepository = mock(WaitlistRepository.class);

    private final UUID eventId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();

    private final WaitlistEntry entry =
            WaitlistEntry.join(eventId, participantId, Instant.parse("2026-12-29T12:00:00Z"));

    private final WaitlistLifecycleEvents lifecycleEvents = mock(WaitlistLifecycleEvents.class);

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

    private final WithdrawWaitlistService service =
            new WithdrawWaitlistService(participationRepository, waitlistRepository, clock, lifecycleEvents);

    @Test
    void shouldWithdrawWaitingEntry() {
        mockEvent();
        mockEntry();

        when(waitlistRepository.updateStatus(entry)).thenReturn(true);

        service.execute(new WithdrawWaitlistCommand(eventId, entry.id(), participantId));

        assertEquals(WaitlistStatus.WITHDRAWN, entry.status());

        verify(waitlistRepository).updateStatus(entry);
    }

    @Test
    void shouldRejectWhenEventDoesNotExist() {
        when(participationRepository.lockById(eventId)).thenReturn(Optional.empty());

        assertRejected(Reason.EVENT_NOT_FOUND);

        verify(waitlistRepository, never()).updateStatus(any());
    }

    @Test
    void shouldRejectWhenWaitlistEntryDoesNotExist() {
        mockEvent();

        when(waitlistRepository.findByIdAndEventId(entry.id(), eventId)).thenReturn(Optional.empty());

        assertRejected(Reason.WAITLIST_ENTRY_NOT_FOUND);

        verify(waitlistRepository, never()).updateStatus(any());
    }

    @Test
    void shouldRejectWithdrawalAfterPromotion() {
        mockEvent();

        entry.promote();

        mockEntry();

        assertRejected(Reason.WITHDRAWAL_NOT_ALLOWED);

        verify(waitlistRepository, never()).updateStatus(any());
    }

    @Test
    void shouldRejectWhenStatusCannotBeUpdated() {
        mockEvent();
        mockEntry();

        when(waitlistRepository.updateStatus(entry)).thenReturn(false);

        assertRejected(Reason.WITHDRAWAL_NOT_ALLOWED);
    }

    @Test
    void shouldHideAnotherParticipantsEntryBeforeWithdrawal() {
        mockEvent();
        mockEntry();
        var command = new WithdrawWaitlistCommand(eventId, entry.id(), UUID.randomUUID());

        var rejected = assertThrows(WaitlistRejectedException.class, () -> service.execute(command));

        assertEquals(Reason.WAITLIST_ENTRY_NOT_FOUND, rejected.getReason());
        assertEquals(WaitlistStatus.WAITING, entry.status());
        verify(waitlistRepository, never()).updateStatus(any());
        verifyNoInteractions(lifecycleEvents);
    }

    @Test
    void shouldRejectInvalidCommand() {
        assertThrows(InvalidWaitlistEntryException.class, () -> service.execute(null));

        assertThrows(
                InvalidWaitlistEntryException.class,
                () -> service.execute(new WithdrawWaitlistCommand(null, entry.id(), participantId)));

        assertThrows(
                InvalidWaitlistEntryException.class,
                () -> service.execute(new WithdrawWaitlistCommand(eventId, null, participantId)));

        verify(waitlistRepository, never()).updateStatus(any());
    }

    private void mockEvent() {
        when(participationRepository.lockById(eventId))
                .thenReturn(Optional.of(
                        new WaitlistEvent(eventId, 10, true, clock.instant().plusSeconds(1))));
    }

    private void mockEntry() {
        when(waitlistRepository.findByIdAndEventId(entry.id(), eventId)).thenReturn(Optional.of(entry));
    }

    private void assertRejected(Reason reason) {
        var exception = assertThrows(
                WaitlistRejectedException.class,
                () -> service.execute(new WithdrawWaitlistCommand(eventId, entry.id(), participantId)));

        assertEquals(reason, exception.getReason());
    }
}
