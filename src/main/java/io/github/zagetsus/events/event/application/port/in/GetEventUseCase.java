package io.github.zagetsus.events.event.application.port.in;

import io.github.zagetsus.events.event.application.model.EventDetails;

import java.util.UUID;

public interface GetEventUseCase {

    EventDetails execute(UUID eventId);
}