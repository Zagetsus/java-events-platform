package io.github.zagetsus.events.registration.application.port.out;

import io.github.zagetsus.events.registration.domain.model.Registration;
import java.time.Instant;
import java.util.UUID;

public interface RegistrationLifecycleEvents {

    void registrationConfirmed(Registration registration, Instant occurredAt);

    void registrationCancelled(Registration registration, Instant occurredAt);

    void waitlistPromoted(Registration registration, UUID waitlistEntryId, Instant occurredAt);
}
