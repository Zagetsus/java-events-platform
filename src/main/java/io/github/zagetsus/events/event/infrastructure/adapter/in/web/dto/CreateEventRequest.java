package io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Data required to create an event")
public record CreateEventRequest(
        @Schema(
                description = "Unique identifier of the organizer",
                example = "a20b4be1-f85d-4c17-b72d-d673e8445878"
        )
        @NotNull
        UUID organizerId,

        @Schema(
                description = "Event title",
                example = "Java Engineering Conference"
        )
        @NotBlank
        String title,

        @Schema(
                description = "Event start date and time. Must be in the future.",
                example = "2030-06-15T14:00:00Z"
        )
        @NotNull
        Instant startsAt,

        @Schema(
                description = "Maximum number of participants",
                example = "250"
        )
        @NotNull
        @Positive
        Integer capacity
) {
}