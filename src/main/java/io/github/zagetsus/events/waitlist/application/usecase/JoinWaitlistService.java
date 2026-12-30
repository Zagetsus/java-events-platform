package io.github.zagetsus.events.waitlist.application.usecase;

import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException.Reason;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistLifecycleEvents;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistParticipationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import java.time.Clock;
import java.util.UUID;

public class JoinWaitlistService implements JoinWaitlistUseCase {

    private final WaitlistParticipationRepository participationRepository;
    private final WaitlistRepository waitlistRepository;
    private final Clock clock;
    private final WaitlistLifecycleEvents lifecycleEvents;

    public JoinWaitlistService(
            WaitlistParticipationRepository participationRepository,
            WaitlistRepository waitlistRepository,
            Clock clock,
            WaitlistLifecycleEvents lifecycleEvents) {

        this.participationRepository = participationRepository;
        this.waitlistRepository = waitlistRepository;
        this.clock = clock;
        this.lifecycleEvents = lifecycleEvents;
    }

    @Override
    public UUID execute(JoinWaitlistCommand command) {
        if (command == null || command.eventId() == null || command.participantId() == null) {

            throw new InvalidWaitlistEntryException("Event and participant identifiers are required");
        }

        var event = participationRepository
                .lockById(command.eventId())
                .orElseThrow(() ->
                        new WaitlistRejectedException(Reason.EVENT_NOT_FOUND, "Event not found: " + command.eventId()));

        if (!event.open()) {
            throw new WaitlistRejectedException(Reason.EVENT_NOT_OPEN, "Event is not open for waitlist enrollment");
        }

        var now = clock.instant();
        if (!now.isBefore(event.startsAt())) {
            throw new WaitlistRejectedException(Reason.EVENT_ALREADY_STARTED, "Event has already started");
        }

        if (participationRepository.existsConfirmedRegistration(event.id(), command.participantId())) {

            throw new WaitlistRejectedException(
                    Reason.DUPLICATE_REGISTRATION, "Participant already has a confirmed registration");
        }

        if (waitlistRepository.existsWaitingEntry(event.id(), command.participantId())) {

            throw new WaitlistRejectedException(
                    Reason.DUPLICATE_WAITLIST_ENTRY, "Participant already has an active waitlist entry");
        }

        if (participationRepository.countConfirmedRegistrations(event.id()) < event.capacity()) {

            throw new WaitlistRejectedException(Reason.CAPACITY_AVAILABLE, "Event still has available capacity");
        }

        var entry = WaitlistEntry.join(event.id(), command.participantId(), now);

        waitlistRepository.save(entry);

        lifecycleEvents.waitlistJoined(entry, entry.joinedAt());

        return entry.id();
    }
}
