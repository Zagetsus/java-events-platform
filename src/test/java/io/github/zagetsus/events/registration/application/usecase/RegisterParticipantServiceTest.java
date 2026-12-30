package io.github.zagetsus.events.registration.application.usecase;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationWaitlistRepository;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RegisterParticipantServiceTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID PARTICIPANT_ID = UUID.randomUUID();

    private static final Instant STARTS_AT = Instant.parse("2027-01-15T14:00:00Z");
    private static final Instant NOW = STARTS_AT.minusNanos(1);

    private static final int CAPACITY = 10;

    private final RegistrationWaitlistRepository waitlistRepository = mock(RegistrationWaitlistRepository.class);

    @Mock
    private RegistrationEventRepository eventRepository;

    @Mock
    private RegistrationRepository registrationRepository;

    private final Clock clock = spy(Clock.fixed(NOW, ZoneOffset.UTC));

    private RegisterParticipantService service;

    private final RegistrationLifecycleEvents lifecycleEvents = mock(RegistrationLifecycleEvents.class);

    @BeforeEach
    void setUp() {
        service = new RegisterParticipantService(
                eventRepository, registrationRepository, clock, waitlistRepository, lifecycleEvents);
    }

    @Test
    void shouldRegisterOneNanosecondBeforeStartWhenCapacityIsAvailable() {
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.of(createEvent(true)));

        when(registrationRepository.existsConfirmedRegistration(EVENT_ID, PARTICIPANT_ID))
                .thenReturn(false);

        when(registrationRepository.countConfirmedRegistrations(EVENT_ID)).thenReturn(9L);

        var registrationId = service.execute(createCommand());

        var captor = ArgumentCaptor.forClass(Registration.class);

        var order = inOrder(eventRepository, clock, registrationRepository);

        order.verify(eventRepository).lockById(EVENT_ID);
        order.verify(clock).instant();

        order.verify(registrationRepository).existsConfirmedRegistration(EVENT_ID, PARTICIPANT_ID);

        order.verify(registrationRepository).countConfirmedRegistrations(EVENT_ID);

        order.verify(registrationRepository).save(captor.capture());

        var registration = captor.getValue();

        assertNotNull(registrationId);
        assertEquals(registrationId, registration.getId());
        assertEquals(EVENT_ID, registration.getEventId());
        assertEquals(PARTICIPANT_ID, registration.getParticipantId());
        assertEquals(NOW, registration.getRegisteredAt());
        assertEquals(RegistrationStatus.CONFIRMED, registration.getStatus());
    }

    @Test
    void shouldRejectInvalidCommands() {
        assertThrows(InvalidRegistrationException.class, () -> service.execute(null));

        assertThrows(
                InvalidRegistrationException.class,
                () -> service.execute(new RegisterParticipantCommand(null, PARTICIPANT_ID)));

        assertThrows(
                InvalidRegistrationException.class,
                () -> service.execute(new RegisterParticipantCommand(EVENT_ID, null)));

        verifyNoInteractions(eventRepository, registrationRepository);
    }

    @Test
    void shouldRejectRegistrationWhenEventDoesNotExist() {
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.empty());

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.EVENT_NOT_FOUND, exception.getReason());

        verifyNoInteractions(registrationRepository);
    }

    @Test
    void shouldRejectRegistrationWhenEventIsNotOpen() {
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.of(createEvent(false)));

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.EVENT_NOT_OPEN, exception.getReason());

        verifyNoInteractions(registrationRepository);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1})
    void shouldRejectRegistrationAtAndAfterStart(long elapsedNanos) {
        doReturn(STARTS_AT.plusNanos(elapsedNanos)).when(clock).instant();
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.of(createEvent(true)));

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.EVENT_ALREADY_STARTED, exception.getReason());
        verifyNoInteractions(registrationRepository, waitlistRepository, lifecycleEvents);
    }

    @Test
    void shouldRejectDuplicateRegistration() {
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.of(createEvent(true)));

        when(registrationRepository.existsConfirmedRegistration(EVENT_ID, PARTICIPANT_ID))
                .thenReturn(true);

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.DUPLICATE_REGISTRATION, exception.getReason());

        verify(registrationRepository).existsConfirmedRegistration(EVENT_ID, PARTICIPANT_ID);

        verifyNoMoreInteractions(registrationRepository);
    }

    @ParameterizedTest
    @ValueSource(longs = {10L, 11L})
    void shouldRejectRegistrationWhenCapacityIsReached(long confirmedRegistrations) {
        when(eventRepository.lockById(EVENT_ID)).thenReturn(Optional.of(createEvent(true)));

        when(registrationRepository.existsConfirmedRegistration(EVENT_ID, PARTICIPANT_ID))
                .thenReturn(false);

        when(registrationRepository.countConfirmedRegistrations(EVENT_ID)).thenReturn(confirmedRegistrations);

        var exception = assertThrows(RegistrationRejectedException.class, () -> service.execute(createCommand()));

        assertEquals(Reason.CAPACITY_REACHED, exception.getReason());

        verify(registrationRepository, never()).save(any(Registration.class));
    }

    private RegistrationEvent createEvent(boolean open) {
        return new RegistrationEvent(EVENT_ID, CAPACITY, open, STARTS_AT);
    }

    private RegisterParticipantCommand createCommand() {
        return new RegisterParticipantCommand(EVENT_ID, PARTICIPANT_ID);
    }
}
