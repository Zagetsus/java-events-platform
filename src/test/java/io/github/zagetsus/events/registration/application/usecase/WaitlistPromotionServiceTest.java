package io.github.zagetsus.events.registration.application.usecase;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationWaitlistRepository;
import io.github.zagetsus.events.registration.application.port.out.WaitlistCandidate;
import io.github.zagetsus.events.registration.domain.model.Registration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WaitlistPromotionServiceTest {

    private final RegistrationRepository registrationRepository = mock(RegistrationRepository.class);

    private final RegistrationWaitlistRepository waitlistRepository = mock(RegistrationWaitlistRepository.class);

    private final RegistrationLifecycleEvents lifecycleEvents = mock(RegistrationLifecycleEvents.class);

    private final WaitlistPromotionService service =
            new WaitlistPromotionService(registrationRepository, waitlistRepository, lifecycleEvents);

    private final UUID eventId = UUID.randomUUID();
    private final UUID entryId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();

    private final Instant now = Instant.parse("2026-12-29T12:00:00Z");

    private final RegistrationEvent event = new RegistrationEvent(eventId, 10, true, now.plusSeconds(3600));

    @Test
    void shouldPromoteOldestWaitingParticipant() {
        mockCandidate();

        when(waitlistRepository.markPromoted(eventId, entryId)).thenReturn(true);

        service.promoteNext(event, now);

        verify(registrationRepository).save(any(Registration.class));
        verify(waitlistRepository).markPromoted(eventId, entryId);
    }

    @Test
    void shouldNotPromoteWhenEventIsFull() {
        when(registrationRepository.countConfirmedRegistrations(eventId)).thenReturn(10L);

        service.promoteNext(event, now);

        verify(registrationRepository, never()).save(any());

        verifyNoInteractions(waitlistRepository);
    }

    @Test
    void shouldNotPromoteWhenEventIsNotOpen() {
        var closedEvent = new RegistrationEvent(eventId, 10, false, now.plusSeconds(3600));

        service.promoteNext(closedEvent, now);

        verifyNoInteractions(registrationRepository, waitlistRepository);
    }

    @Test
    void shouldNotPromoteWhenEventHasStarted() {
        service.promoteNext(event, event.startsAt());

        verifyNoInteractions(registrationRepository, waitlistRepository);
    }

    @Test
    void shouldNotPromoteWhenWaitlistIsEmpty() {
        when(waitlistRepository.findOldestWaitingEntry(eventId)).thenReturn(Optional.empty());

        service.promoteNext(event, now);

        verify(registrationRepository, never()).save(any());
    }

    @Test
    void shouldFailWhenParticipantAlreadyHasConfirmedRegistration() {
        mockCandidate();

        when(registrationRepository.existsConfirmedRegistration(eventId, participantId))
                .thenReturn(true);

        assertThrows(IllegalStateException.class, () -> service.promoteNext(event, now));

        verify(registrationRepository, never()).save(any());

        verify(waitlistRepository, never()).markPromoted(eventId, entryId);
    }

    @Test
    void shouldFailWhenWaitlistStatusCannotBeUpdated() {
        mockCandidate();

        when(waitlistRepository.markPromoted(eventId, entryId)).thenReturn(false);

        assertThrows(IllegalStateException.class, () -> service.promoteNext(event, now));

        verify(registrationRepository).save(any(Registration.class));
    }

    private void mockCandidate() {
        when(waitlistRepository.findOldestWaitingEntry(eventId))
                .thenReturn(Optional.of(new WaitlistCandidate(entryId, participantId)));
    }
}
