package io.github.zagetsus.events.event.application.port.out;

import io.github.zagetsus.events.event.domain.model.Event;
import java.time.Instant;

public interface EventLifecycleEvents {

    void eventCreated(Event event, Instant occurredAt);

    void eventCancelled(Event event, Instant occurredAt);
}
