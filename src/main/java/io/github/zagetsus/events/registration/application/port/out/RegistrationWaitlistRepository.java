package io.github.zagetsus.events.registration.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface RegistrationWaitlistRepository {

    Optional<WaitlistCandidate> findOldestWaitingEntry(UUID eventId);

    boolean markPromoted(UUID eventId, UUID waitlistEntryId);
}
