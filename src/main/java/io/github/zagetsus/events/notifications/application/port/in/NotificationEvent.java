package io.github.zagetsus.events.notifications.application.port.in;

import java.time.Instant;
import java.util.UUID;

public record NotificationEvent(
        UUID messageId,
        UUID eventId,
        String type,
        int version,
        Instant occurredAt,
        UUID organizerId,
        UUID participantId) {}
