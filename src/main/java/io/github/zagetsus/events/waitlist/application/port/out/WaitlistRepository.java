package io.github.zagetsus.events.waitlist.application.port.out;

import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import java.util.Optional;
import java.util.UUID;

public interface WaitlistRepository {

    void save(WaitlistEntry entry);

    Optional<WaitlistEntry> findByIdAndEventId(UUID id, UUID eventId);

    boolean existsWaitingEntry(UUID eventId, UUID participantId);

    Optional<WaitlistEntry> findOldestWaitingEntry(UUID eventId);

    boolean updateStatus(WaitlistEntry entry);
}
