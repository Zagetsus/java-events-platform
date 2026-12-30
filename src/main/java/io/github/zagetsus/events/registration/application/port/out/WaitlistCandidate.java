package io.github.zagetsus.events.registration.application.port.out;

import java.util.UUID;

public record WaitlistCandidate(UUID waitlistEntryId, UUID participantId) {}
