package io.github.zagetsus.events.event.application.port.out;

import io.github.zagetsus.events.event.domain.model.Event;

public interface EventRepository {

    void save(Event event);
}
