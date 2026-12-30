package io.github.zagetsus.events.registration.application.usecase;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationWaitlistRepository;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import io.github.zagetsus.events.registration.domain.model.Registration;
import java.time.Clock;
import java.util.UUID;

public class RegisterParticipantService implements RegisterParticipantUseCase {

    private final RegistrationEventRepository eventRepository;
    private final RegistrationRepository registrationRepository;
    private final Clock clock;
    private final RegistrationWaitlistRepository waitlistRepository;
    private final RegistrationLifecycleEvents lifecycleEvents;

    public RegisterParticipantService(
            RegistrationEventRepository eventRepository,
            RegistrationRepository registrationRepository,
            Clock clock,
            RegistrationWaitlistRepository waitlistRepository,
            RegistrationLifecycleEvents lifecycleEvents) {

        this.eventRepository = eventRepository;
        this.registrationRepository = registrationRepository;
        this.clock = clock;
        this.waitlistRepository = waitlistRepository;
        this.lifecycleEvents = lifecycleEvents;
    }

    @Override
    public UUID execute(RegisterParticipantCommand command) {
        if (command == null || command.eventId() == null || command.participantId() == null) {

            throw new InvalidRegistrationException("Event and participant identifiers are required");
        }

        var event = eventRepository
                .lockById(command.eventId())
                .orElseThrow(() -> new RegistrationRejectedException(
                        Reason.EVENT_NOT_FOUND, "Event not found: " + command.eventId()));

        if (!event.open()) {
            throw new RegistrationRejectedException(Reason.EVENT_NOT_OPEN, "Event is not open for registrations");
        }

        var now = clock.instant();
        if (!now.isBefore(event.startsAt())) {
            throw new RegistrationRejectedException(Reason.EVENT_ALREADY_STARTED, "Event has already started");
        }

        if (registrationRepository.existsConfirmedRegistration(event.id(), command.participantId())) {

            throw new RegistrationRejectedException(
                    Reason.DUPLICATE_REGISTRATION, "Participant already has a confirmed registration");
        }

        if (registrationRepository.countConfirmedRegistrations(event.id()) >= event.capacity()) {

            throw new RegistrationRejectedException(Reason.CAPACITY_REACHED, "Event capacity has been reached");
        }

        if (waitlistRepository.findOldestWaitingEntry(event.id()).isPresent()) {

            throw new RegistrationRejectedException(
                    Reason.WAITLIST_PRIORITY, "Available capacity is reserved for waiting participants");
        }

        var registration = Registration.confirm(UUID.randomUUID(), event.id(), command.participantId(), now);

        registrationRepository.save(registration);

        lifecycleEvents.registrationConfirmed(registration, registration.getRegisteredAt());

        return registration.getId();
    }
}
