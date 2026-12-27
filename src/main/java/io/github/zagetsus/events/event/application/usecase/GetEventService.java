package io.github.zagetsus.events.event.application.usecase;

import io.github.zagetsus.events.event.application.exception.EventNotFoundException;
import io.github.zagetsus.events.event.application.model.EventDetails;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;

import java.util.Objects;
import java.util.UUID;

public final class GetEventService implements GetEventUseCase {

    private final EventQueryRepository eventQueryRepository;

    public GetEventService(EventQueryRepository eventQueryRepository) {
        this.eventQueryRepository =
                Objects.requireNonNull(eventQueryRepository);
    }

    @Override
    public EventDetails execute(UUID eventId) {
        Objects.requireNonNull(eventId);

        return eventQueryRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException(eventId));
    }
}