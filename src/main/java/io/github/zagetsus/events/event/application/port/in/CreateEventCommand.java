package io.github.zagetsus.events.event.application.port.in;

import java.time.Instant;
import java.util.UUID;

public record CreateEventCommand(UUID actorId, String title, Instant startsAt, int capacity) {}
