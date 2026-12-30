package io.github.zagetsus.events.waitlist.application.port.out;

import java.util.UUID;

public interface WaitlistInvalidationRepository {

    void invalidateWaitingEntries(UUID eventId);
}
