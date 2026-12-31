package io.github.zagetsus.events.event.application.port.in;

import java.util.UUID;

public record CancelEventCommand(UUID eventId, UUID actorId) {}
