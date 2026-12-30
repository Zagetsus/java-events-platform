package io.github.zagetsus.events.infrastructure.integration.participation;

import io.github.zagetsus.events.event.application.port.out.EventParticipationInvalidator;
import io.github.zagetsus.events.registration.application.port.out.RegistrationInvalidationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistInvalidationRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class EventParticipationInvalidationAdapter implements EventParticipationInvalidator {

    private final RegistrationInvalidationRepository registrationRepository;
    private final WaitlistInvalidationRepository waitlistRepository;

    public EventParticipationInvalidationAdapter(
            RegistrationInvalidationRepository registrationRepository,
            WaitlistInvalidationRepository waitlistRepository) {

        this.registrationRepository = registrationRepository;
        this.waitlistRepository = waitlistRepository;
    }

    @Override
    public void invalidate(UUID eventId) {
        registrationRepository.cancelConfirmedRegistrations(eventId);

        waitlistRepository.invalidateWaitingEntries(eventId);
    }
}
