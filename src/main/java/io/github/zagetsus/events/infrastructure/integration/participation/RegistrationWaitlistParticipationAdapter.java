package io.github.zagetsus.events.infrastructure.integration.participation;

import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistEvent;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistParticipationRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RegistrationWaitlistParticipationAdapter implements WaitlistParticipationRepository {

    private final RegistrationEventRepository eventRepository;
    private final RegistrationRepository registrationRepository;

    public RegistrationWaitlistParticipationAdapter(
            RegistrationEventRepository eventRepository, RegistrationRepository registrationRepository) {

        this.eventRepository = eventRepository;
        this.registrationRepository = registrationRepository;
    }

    @Override
    public Optional<WaitlistEvent> lockById(UUID eventId) {
        return eventRepository
                .lockById(eventId)
                .map(event -> new WaitlistEvent(event.id(), event.capacity(), event.open(), event.startsAt()));
    }

    @Override
    public boolean existsConfirmedRegistration(UUID eventId, UUID participantId) {

        return registrationRepository.existsConfirmedRegistration(eventId, participantId);
    }

    @Override
    public long countConfirmedRegistrations(UUID eventId) {
        return registrationRepository.countConfirmedRegistrations(eventId);
    }
}
