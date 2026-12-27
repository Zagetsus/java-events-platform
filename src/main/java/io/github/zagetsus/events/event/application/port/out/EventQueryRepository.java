package io.github.zagetsus.events.event.application.port.out;

import io.github.zagetsus.events.event.application.model.EventDetails;

import java.util.Optional;
import java.util.UUID;

public interface EventQueryRepository {

    Optional<EventDetails> findById(UUID eventId);
}