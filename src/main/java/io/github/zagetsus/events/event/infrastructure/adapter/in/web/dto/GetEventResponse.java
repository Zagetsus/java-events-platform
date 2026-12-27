package io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto;

import io.github.zagetsus.events.event.application.model.EventDetails;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Detailed representation of an event")
public record GetEventResponse(
        @Schema(
                description = "Unique identifier of the event",
                example = "82b15708-05d1-40ff-88fd-7f0df9012d60"
        )
        UUID id,

        @Schema(
                description = "Unique identifier of the organizer",
                example = "a20b4be1-f85d-4c17-b72d-d673e8445878"
        )
        UUID organizerId,

        @Schema(
                description = "Event title",
                example = "Java Engineering Conference"
        )
        String title,

        @Schema(
                description = "Event start date and time",
                example = "2030-06-15T14:00:00Z"
        )
        Instant startsAt,

        @Schema(
                description = "Maximum number of participants",
                example = "250"
        )
        int capacity,

        @Schema(
                description = "Current lifecycle status of the event",
                allowableValues = {"OPEN", "CANCELLED", "COMPLETED"},
                example = "OPEN"
        )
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