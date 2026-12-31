package io.github.zagetsus.events.waitlist.application.usecase;

import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException.Reason;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistLifecycleEvents;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistParticipationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import java.time.Clock;

public class WithdrawWaitlistService implements WithdrawWaitlistUseCase {

    private final WaitlistParticipationRepository participationRepository;
    private final WaitlistRepository waitlistRepository;
    private final Clock clock;
    private final WaitlistLifecycleEvents lifecycleEvents;

    public WithdrawWaitlistService(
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
    public void execute(WithdrawWaitlistCommand command) {
        if (command == null || command.eventId() == null || command.waitlistEntryId() == null) {

            throw new InvalidWaitlistEntryException("Event and waitlist entry identifiers are required");
        }

        var event = participationRepository
                .lockById(command.eventId())
                .orElseThrow(() ->
                        new WaitlistRejectedException(Reason.EVENT_NOT_FOUND, "Event not found: " + command.eventId()));

        var entry = waitlistRepository
                .findByIdAndEventId(command.waitlistEntryId(), event.id())
                .filter(candidate -> candidate.participantId().equals(command.actorId()))
                .orElseThrow(() -> new WaitlistRejectedException(
                        Reason.WAITLIST_ENTRY_NOT_FOUND, "Waitlist entry not found: " + command.waitlistEntryId()));

        try {
            entry.withdraw();
        } catch (InvalidWaitlistEntryException exception) {
            throw new WaitlistRejectedException(Reason.WITHDRAWAL_NOT_ALLOWED, exception.getMessage());
        }

        if (!waitlistRepository.updateStatus(entry)) {
            throw new WaitlistRejectedException(Reason.WITHDRAWAL_NOT_ALLOWED, "Waitlist entry is no longer waiting");
        }

        lifecycleEvents.waitlistWithdrawn(entry, clock.instant());
    }
}
