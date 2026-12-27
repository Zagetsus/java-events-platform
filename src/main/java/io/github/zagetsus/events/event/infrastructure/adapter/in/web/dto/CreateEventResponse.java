package io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Result of a successful event creation")
public record CreateEventResponse(

        @Schema(
                description = "Unique identifier of the created event",
                example = "82b15708-05d1-40ff-88fd-7f0df9012d60"
        )
        UUID id
) {
}