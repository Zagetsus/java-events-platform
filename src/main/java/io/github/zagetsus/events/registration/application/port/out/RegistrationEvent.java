package io.github.zagetsus.events.registration.application.port.out;

import java.time.Instant;
import java.util.UUID;

public record RegistrationEvent(UUID id, int capacity, boolean open, Instant startsAt) {}
