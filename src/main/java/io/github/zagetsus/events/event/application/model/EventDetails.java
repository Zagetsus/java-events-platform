package io.github.zagetsus.events.event.application.model;

import io.github.zagetsus.events.event.domain.model.EventStatus;

import java.time.Instant;
import java.util.UUID;

public record EventDetails(
        UUID id,
        UUID organizerId,
        String title,
        Instant startsAt,
        int capacity,
        EventStatus status
) {}