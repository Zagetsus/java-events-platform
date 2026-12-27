package io.github.zagetsus.events.event.application.usecase;

import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

public final class CreateEventService implements CreateEventUseCase {

    private final EventRepository eventRepository;
    private final Clock clock;

    public CreateEventService(
            EventRepository eventRepository,
            Clock clock
    ) {
        this.eventRepository = Objects.requireNonNull(eventRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public UUID execute(CreateEventCommand command) {
        Objects.requireNonNull(command);

        var event = Event.create(
                UUID.randomUUID(),
                command.organizerId(),
                command.title(),
                command.startsAt(),
                command.capacity(),
                clock.instant()
        );

        eventRepository.save(event);

        return event.getId();
    }
}