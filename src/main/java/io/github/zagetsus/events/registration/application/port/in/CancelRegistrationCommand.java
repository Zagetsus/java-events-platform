package io.github.zagetsus.events.registration.application.port.in;

import java.util.UUID;

public record CancelRegistrationCommand(UUID eventId, UUID registrationId, UUID actorId) {}
