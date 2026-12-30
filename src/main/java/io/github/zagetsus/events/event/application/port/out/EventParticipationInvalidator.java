package io.github.zagetsus.events.event.application.port.out;

import java.util.UUID;

public interface EventParticipationInvalidator {

    void invalidate(UUID eventId);
}
