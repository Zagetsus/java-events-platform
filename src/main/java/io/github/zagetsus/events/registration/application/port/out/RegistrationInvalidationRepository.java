package io.github.zagetsus.events.registration.application.port.out;

import java.util.UUID;

public interface RegistrationInvalidationRepository {

    void cancelConfirmedRegistrations(UUID eventId);
}
