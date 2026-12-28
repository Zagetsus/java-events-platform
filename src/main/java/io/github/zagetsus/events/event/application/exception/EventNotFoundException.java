package io.github.zagetsus.events.event.application.exception;

import java.util.UUID;

public final class EventNotFoundException extends RuntimeException {

    public EventNotFoundException(UUID eventId) {
        super("Event not found: " + eventId);
    }
}
