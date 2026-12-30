package io.github.zagetsus.events.event.application.port.out;

import io.github.zagetsus.events.event.domain.model.Event;
import java.util.Optional;
import java.util.UUID;

public interface EventCancellationRepository {

    Optional<Event> lockById(UUID eventId);

    void updateStatus(Event event);
}
