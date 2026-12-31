package io.github.zagetsus.events.registration.application.usecase;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import io.github.zagetsus.events.registration.domain.model.Registration;
import io.github.zagetsus.events.registration.domain.model.RegistrationStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CancelRegistrationServiceTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID PARTICIPANT_ID = UUID.randomUUID();
    private static final UUID REGISTRATION_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final Instant STARTS_AT = Instant.parse("2027-01-15T14:00:00Z");

    private final WaitlistPromotionService promotionService = mock(WaitlistPromotionService.class);

    @Mock
    private RegistrationEventRepository eventRepository;

    @Mock
    private RegistrationRepository registrationRepository;

    private CancelRegistrationService service;

    private final RegistrationLifecycleEvents lifecycleEvents = mock(RegistrationLifecycleEvents.class);

    @BeforeEach
    void setUp() {
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);

        service = new CancelRegistrationService(
                eventRepository, registrationRepository, clock, promotionService, lifecycleEvents);
    }

    @Test
    void shouldCancelConfirmedRegistration() {
        givenEvent(STARTS_AT);
        var registration = givenRegistration();

        service.execute(createCommand());

        assertEquals(RegistrationStatus.CANCELLED, registration.getStatus());

        var order = inOrder(eventRepository, registrationRepository);

        order.verify(eventRepository).lockById(EVENT_ID);
        order.verify(registrationRepository).findByIdAndEventId(REGISTRATION_ID, EVENT_ID);
        order.verify(registrationRepository).updateStatus(registration);
    }

    @Test
    void shouldHideAnotherParticipantsRegistrationBeforeCancellation() {
        givenEvent(STARTS_AT);
        var registration = givenRegistration();
        var command = new CancelRegistrationCommand(EVENT_ID, REGISTRATION_ID, UUID.randomUUID());

        var rejected = assertThrows(RegistrationRejectedException.class, () -> service.execute(command));

        assertEquals(Reason.REGISTRATION_NOT_FOUND, rejected.getReason());
        assertEquals(RegistrationStatus.CONFIRMED, registration.getStatus());
        verify(registrationRepository, never()).updateStatus(any());
        verifyNoInteractions(lifecycleEvents, promotionService);
    }

    @Test
    void shouldRejectInvalidCommand() {
        assertThrows(InvalidRegistrationException.class, () -> service.execute(null));

        assertThrows(
                InvalidRegistrationException.class,
                () -> service.execute(new CancelRegistrationCommand(null, REGISTRATION_ID, PARTICIPANT_ID)));

        assertThrows(
                InvalidRegistrationException.class,
                () -> service.execute(new CancelRegistrationCommand(EVENT_ID, null, PARTICIPANT_ID)));

        verifyNoInteractions(eventRepository, registrationRepository);
    }

    @Test
    void shouldRejectCancellationWhenEventDoesNotExist() {
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.empty());

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.EVENT_NOT_FOUND, exception.getReason());

        verifyNoInteractions(registrationRepository);
    }

    @Test
    void shouldRejectCancellationWhenRegistrationDoesNotExist() {
        givenEvent(STARTS_AT);

        when(registrationRepository.findByIdAndEventId(REGISTRATION_ID, EVENT_ID))
                .thenReturn(Optional.empty());

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.REGISTRATION_NOT_FOUND, exception.getReason());

        verify(registrationRepository, never()).updateStatus(any(Registration.class));
    }

    @Test
    void shouldRejectCancellationWhenEventHasStarted() {
        givenEvent(NOW);
        var registration = givenRegistration();

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.CANCELLATION_NOT_ALLOWED, exception.getReason());
        assertEquals(RegistrationStatus.CONFIRMED, registration.getStatus());

        verify(registrationRepository, never()).updateStatus(any(Registration.class));
    }

    @Test
    void shouldRejectAlreadyCancelledRegistration() {
        givenEvent(STARTS_AT);
        var registration = givenRegistration();

        registration.cancel(STARTS_AT, NOW);

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.CANCELLATION_NOT_ALLOWED, exception.getReason());

        verify(registrationRepository, never()).updateStatus(any(Registration.class));
    }

    private void givenEvent(Instant startsAt) {
        when(eventRepository.lockById(EVENT_ID))
                .thenReturn(Optional.of(new RegistrationEvent(EVENT_ID, 10, true, startsAt)));
    }

    private Registration givenRegistration() {
        var registration = Registration.confirm(REGISTRATION_ID, EVENT_ID, PARTICIPANT_ID, NOW.minusSeconds(60));

        when(registrationRepository.findByIdAndEventId(REGISTRATION_ID, EVENT_ID))
                .thenReturn(Optional.of(registration));

        return registration;
    }

    private CancelRegistrationCommand createCommand() {
        return new CancelRegistrationCommand(EVENT_ID, REGISTRATION_ID, PARTICIPANT_ID);
    }
}
