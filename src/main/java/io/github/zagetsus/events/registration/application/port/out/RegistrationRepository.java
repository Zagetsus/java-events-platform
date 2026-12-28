package io.github.zagetsus.events.registration.application.port.out;

import io.github.zagetsus.events.registration.domain.model.Registration;
import java.util.Optional;
import java.util.UUID;

public interface RegistrationRepository {

    void save(Registration registration);

    boolean existsConfirmedRegistration(UUID eventId, UUID participantId);

    long countConfirmedRegistrations(UUID eventId);

    Optional<Registration> findByIdAndEventId(UUID registrationId, UUID eventId);

    void updateStatus(Registration registration);
}
