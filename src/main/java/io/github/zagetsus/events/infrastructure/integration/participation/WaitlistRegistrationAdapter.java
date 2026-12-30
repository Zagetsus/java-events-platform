package io.github.zagetsus.events.infrastructure.integration.participation;

import io.github.zagetsus.events.registration.application.port.out.RegistrationWaitlistRepository;
import io.github.zagetsus.events.registration.application.port.out.WaitlistCandidate;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class WaitlistRegistrationAdapter implements RegistrationWaitlistRepository {

    private final WaitlistRepository waitlistRepository;

    public WaitlistRegistrationAdapter(WaitlistRepository waitlistRepository) {

        this.waitlistRepository = waitlistRepository;
    }

    @Override
    public Optional<WaitlistCandidate> findOldestWaitingEntry(UUID eventId) {

        return waitlistRepository
                .findOldestWaitingEntry(eventId)
                .map(entry -> new WaitlistCandidate(entry.id(), entry.participantId()));
    }

    @Override
    public boolean markPromoted(UUID eventId, UUID waitlistEntryId) {

        var entry =
                waitlistRepository.findByIdAndEventId(waitlistEntryId, eventId).orElse(null);

        if (entry == null || !entry.isWaiting()) {
            return false;
        }

        entry.promote();

        return waitlistRepository.updateStatus(entry);
    }
}
