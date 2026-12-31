package io.github.zagetsus.events.event.application.usecase;

import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException;
import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException.Reason;
import io.github.zagetsus.events.event.application.port.in.CancelEventCommand;
import io.github.zagetsus.events.event.application.port.in.CancelEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventCancellationRepository;
import io.github.zagetsus.events.event.application.port.out.EventLifecycleEvents;
import io.github.zagetsus.events.event.application.port.out.EventParticipationInvalidator;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import java.time.Clock;

public class CancelEventService implements CancelEventUseCase {

    private final EventCancellationRepository eventRepository;
    private final EventParticipationInvalidator participationInvalidator;

    private final Clock clock;
    private final EventLifecycleEvents lifecycleEvents;

    public CancelEventService(
            EventCancellationRepository eventRepository,
            EventParticipationInvalidator participationInvalidator,
            Clock clock,
            EventLifecycleEvents lifecycleEvents) {

        this.eventRepository = eventRepository;
        this.participationInvalidator = participationInvalidator;
        this.clock = clock;
        this.lifecycleEvents = lifecycleEvents;
    }

    @Override
    public void execute(CancelEventCommand command) {
        if (command == null || command.eventId() == null) {
            throw new InvalidEventException("Event ID is required");
        }

        var event = eventRepository
                .lockById(command.eventId())
                .orElseThrow(() -> new EventCancellationRejectedException(
                        Reason.EVENT_NOT_FOUND, "Event not found: " + command.eventId()));

        if (!event.getOrganizerId().equals(command.actorId())) {
            throw new EventCancellationRejectedException(Reason.NOT_OWNER, "Access denied.");
        }

        try {
            event.cancel();

        } catch (InvalidEventException exception) {
            throw new EventCancellationRejectedException(Reason.CANCELLATION_NOT_ALLOWED, exception.getMessage());
        }

        eventRepository.updateStatus(event);

        participationInvalidator.invalidate(event.getId());

        lifecycleEvents.eventCancelled(event, clock.instant());
    }
}
