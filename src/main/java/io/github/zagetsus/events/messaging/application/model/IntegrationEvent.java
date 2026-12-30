package io.github.zagetsus.events.messaging.application.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record IntegrationEvent(UUID id, UUID eventId, String type, int version, Instant occurredAt, String payload) {

    public IntegrationEvent {
        Objects.requireNonNull(id, "Message identifier is required");
        Objects.requireNonNull(eventId, "Event identifier is required");
        Objects.requireNonNull(occurredAt, "Event occurrence timestamp is required");

        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Event type is required");
        }

        if (version < 1) {
            throw new IllegalArgumentException("Event version must be positive");
        }

        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Event payload is required");
        }
    }
}
