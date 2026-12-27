package io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.UUID;

public record CreateEventRequest(

        @NotNull
        UUID organizerId,

        @NotBlank
        String title,

        @NotNull
        Instant startsAt,

        @NotNull
        @Positive
        Integer capacity
) {}