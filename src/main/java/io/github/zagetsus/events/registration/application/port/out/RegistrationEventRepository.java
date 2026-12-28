package io.github.zagetsus.events.registration.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface RegistrationEventRepository {

    Optional<RegistrationEvent> lockById(UUID eventId);
}
