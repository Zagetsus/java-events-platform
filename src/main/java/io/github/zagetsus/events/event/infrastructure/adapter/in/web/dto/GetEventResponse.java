package io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto;

import io.github.zagetsus.events.event.application.model.EventDetails;

import java.time.Instant;
import java.util.UUID;

public record GetEventResponse(
        UUID id,
        UUID organizerId,
        String title,
        Instant startsAt,
        int capacity,
        String status
) {

    public static GetEventResponse from(EventDetails event) {
        return new GetEventResponse(
                event.id(),
                event.organizerId(),
                event.title(),
                event.startsAt(),
                event.capacity(),
                event.status().name()
        );
    }
}