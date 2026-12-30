package io.github.zagetsus.events.registration.application.usecase;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import java.time.Clock;

public class CancelRegistrationService implements CancelRegistrationUseCase {

    private final RegistrationEventRepository eventRepository;
    private final RegistrationRepository registrationRepository;
    private final Clock clock;
    private final WaitlistPromotionService promotionService;

    public CancelRegistrationService(
            RegistrationEventRepository eventRepository,
            RegistrationRepository registrationRepository,
            Clock clock,
            WaitlistPromotionService promotionService) {

        this.eventRepository = eventRepository;
        this.registrationRepository = registrationRepository;
        this.clock = clock;
        this.promotionService = promotionService;
    }

    @Override
    public void execute(CancelRegistrationCommand command) {
        if (command == null || command.eventId() == null || command.registrationId() == null) {

            throw new InvalidRegistrationException("Event and registration identifiers are required");
        }

        var event = eventRepository
                .lockById(command.eventId())
                .orElseThrow(() -> new RegistrationRejectedException(
                        Reason.EVENT_NOT_FOUND, "Event not found: " + command.eventId()));

        var registration = registrationRepository
                .findByIdAndEventId(command.registrationId(), event.id())
                .orElseThrow(() -> new RegistrationRejectedException(
                        Reason.REGISTRATION_NOT_FOUND, "Registration not found: " + command.registrationId()));

        var now = clock.instant();

        try {
            registration.cancel(event.startsAt(), now);
        } catch (InvalidRegistrationException exception) {
            throw new RegistrationRejectedException(Reason.CANCELLATION_NOT_ALLOWED, exception.getMessage());
        }

        registrationRepository.updateStatus(registration);

        promotionService.promoteNext(event, now);
    }
}
