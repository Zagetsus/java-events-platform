package io.github.zagetsus.events.registration.application.usecase;

import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationWaitlistRepository;
import io.github.zagetsus.events.registration.domain.model.Registration;
import java.time.Instant;
import java.util.UUID;

public class WaitlistPromotionService {

    private final RegistrationRepository registrationRepository;
    private final RegistrationWaitlistRepository waitlistRepository;
    private final RegistrationLifecycleEvents lifecycleEvents;

    public WaitlistPromotionService(
            RegistrationRepository registrationRepository,
            RegistrationWaitlistRepository waitlistRepository,
            RegistrationLifecycleEvents lifecycleEvents) {

        this.registrationRepository = registrationRepository;
        this.waitlistRepository = waitlistRepository;
        this.lifecycleEvents = lifecycleEvents;
    }

    public void promoteNext(RegistrationEvent event, Instant now) {
        if (!event.open() || !now.isBefore(event.startsAt())) {
            return;
        }

        if (registrationRepository.countConfirmedRegistrations(event.id()) >= event.capacity()) {

            return;
        }

        var candidate = waitlistRepository.findOldestWaitingEntry(event.id()).orElse(null);

        if (candidate == null) {
            return;
        }

        if (registrationRepository.existsConfirmedRegistration(event.id(), candidate.participantId())) {

            throw new IllegalStateException("Waiting participant already has a confirmed registration");
        }

        var registration = Registration.confirm(UUID.randomUUID(), event.id(), candidate.participantId(), now);

        registrationRepository.save(registration);

        if (!waitlistRepository.markPromoted(event.id(), candidate.waitlistEntryId())) {

            throw new IllegalStateException("Failed to mark waitlist entry as promoted");
        }

        lifecycleEvents.waitlistPromoted(registration, candidate.waitlistEntryId(), now);
    }
}
