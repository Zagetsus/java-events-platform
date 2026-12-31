package io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto;

import io.github.zagetsus.events.event.domain.model.Event;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.validator.constraints.CodePointLength;

@Schema(description = "Data required to create an event")
public record CreateEventRequest(
        @Schema(
                description = "Organizer UUID, must match the JWT subject",
                example = "a20b4be1-f85d-4c17-b72d-d673e8445878")
        @NotNull
        UUID organizerId,

        @Schema(
                description = "Event title, up to 255 Unicode code points after trimming",
                maxLength = Event.MAX_TITLE_LENGTH,
                example = "Java Engineering Conference")
        @NotBlank
        @CodePointLength(max = Event.MAX_TITLE_LENGTH)
        String title,

        @Schema(
                description = "Must be in the future after truncation to microseconds.",
                example = "2030-06-15T14:00:00Z")
        @NotNull
        Instant startsAt,

        @Schema(description = "Maximum number of participants", example = "250") @NotNull @Positive
        Integer capacity) {

    public CreateEventRequest {
        if (title != null) {
            title = title.trim();
        }
    }
}
