package io.github.zagetsus.events.waitlist.application.port.out;

import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import java.time.Instant;

public interface WaitlistLifecycleEvents {

    void waitlistJoined(WaitlistEntry entry, Instant occurredAt);

    void waitlistWithdrawn(WaitlistEntry entry, Instant occurredAt);
}
