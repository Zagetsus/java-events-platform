package io.github.zagetsus.events.waitlist.application.port.in;

import java.util.UUID;

public record WithdrawWaitlistCommand(UUID eventId, UUID waitlistEntryId, UUID actorId) {}
