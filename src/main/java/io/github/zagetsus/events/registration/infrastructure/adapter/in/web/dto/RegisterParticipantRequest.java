package io.github.zagetsus.events.registration.infrastructure.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

@Schema(description = "Data required to register a participant in an event")
public record RegisterParticipantRequest(
        @NotNull
        @Schema(
                description = "Participant UUID, must match the JWT subject",
                example = "a20b4be1-f85d-4c17-b72d-d673e8445878")
        UUID participantId) {}
