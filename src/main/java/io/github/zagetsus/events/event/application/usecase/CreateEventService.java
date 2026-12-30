package io.github.zagetsus.events.event.application.usecase;

import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventLifecycleEvents;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

public final class CreateEventService implements CreateEventUseCase {

    private final EventRepository eventRepository;
    private final Clock clock;
    private final EventLifecycleEvents lifecycleEvents;

    public CreateEventService(EventRepository eventRepository, Clock clock, EventLifecycleEvents lifecycleEvents) {

        this.eventRepository = Objects.requireNonNull(eventRepository);
        this.clock = Objects.requireNonNull(clock);
        this.lifecycleEvents = Objects.requireNonNull(lifecycleEvents);
    }

    @Override
    public UUID execute(CreateEventCommand command) {
        Objects.requireNonNull(command);

        var now = clock.instant();

        var event = Event.create(
                UUID.randomUUID(), command.organizerId(), command.title(), command.startsAt(), command.capacity(), now);

        eventRepository.save(event);

        lifecycleEvents.eventCreated(event, now);

        return event.getId();
    }
}
