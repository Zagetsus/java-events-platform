package io.github.zagetsus.events.waitlist.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface WaitlistParticipationRepository {

    Optional<WaitlistEvent> lockById(UUID eventId);

    boolean existsConfirmedRegistration(UUID eventId, UUID participantId);

    long countConfirmedRegistrations(UUID eventId);
}
