package io.github.zagetsus.events.waitlist.application.port.in;

import java.util.UUID;

public record JoinWaitlistCommand(UUID eventId, UUID participantId) {}
