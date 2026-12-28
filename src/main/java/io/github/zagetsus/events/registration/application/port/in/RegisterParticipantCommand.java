package io.github.zagetsus.events.registration.application.port.in;

import java.util.UUID;

public record RegisterParticipantCommand(UUID eventId, UUID participantId) {}
