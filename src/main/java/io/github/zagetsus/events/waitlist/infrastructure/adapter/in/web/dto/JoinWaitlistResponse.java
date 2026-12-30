package io.github.zagetsus.events.waitlist.infrastructure.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(description = "Result of a successful waitlist enrollment")
public record JoinWaitlistResponse(
        @Schema(
                description = "Unique identifier of the waitlist entry",
                example = "82b15708-05d1-40ff-88fd-7f0df9012d60")
        UUID id) {}
