package io.github.zagetsus.events.waitlist.infrastructure.adapter.in.web;

import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
import io.github.zagetsus.events.waitlist.infrastructure.adapter.in.web.dto.JoinWaitlistRequest;
import io.github.zagetsus.events.waitlist.infrastructure.adapter.in.web.dto.JoinWaitlistResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events/{eventId}/waitlist")
@Tag(name = "Waitlist", description = "Participant waitlist management operations")
public class WaitlistController {

    private final JoinWaitlistUseCase joinWaitlistUseCase;
    private final WithdrawWaitlistUseCase withdrawWaitlistUseCase;

    public WaitlistController(
            JoinWaitlistUseCase joinWaitlistUseCase, WithdrawWaitlistUseCase withdrawWaitlistUseCase) {
        this.joinWaitlistUseCase = joinWaitlistUseCase;
        this.withdrawWaitlistUseCase = withdrawWaitlistUseCase;
    }

    @PostMapping
    @Operation(summary = "Join an event waitlist", description = """
            PARTICIPANT required. The participantId must match the JWT subject or the request returns 403.

            Adds a participant to the waitlist of an open event
            when its capacity has been reached and before it starts.

            Entries are ordered according to FIFO rules.
            Participants with an active registration or waitlist
            entry cannot join again.
            """)
    @ApiResponses({
        @ApiResponse(
                responseCode = "201",
                description = "Participant successfully added to the waitlist",
                headers =
                        @Header(
                                name = "Location",
                                description = "URI of the created waitlist entry",
                                schema = @Schema(type = "string", format = "uri-reference")),
                content =
                        @Content(
                                mediaType = "application/json",
                                schema = @Schema(implementation = JoinWaitlistResponse.class))),
        @ApiResponse(
                responseCode = "400",
                description = "Invalid waitlist enrollment request",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class))),
        @ApiResponse(
                responseCode = "404",
                description = "Event not found",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class))),
        @ApiResponse(
                responseCode = "409",
                description = "Waitlist enrollment rejected due to a business rule",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class),
                                examples = {
                                    @ExampleObject(name = "Event not open", value = """
                                    {
                                        "title": "Waitlist rejected",
                                        "status": 409,
                                        "detail": "Event is not open",
                                        "reason": "EVENT_NOT_OPEN"
                                    }
                                    """),
                                    @ExampleObject(name = "Event already started", value = """
                                    {
                                        "title": "Waitlist rejected",
                                        "status": 409,
                                        "detail": "Event has already started",
                                        "reason": "EVENT_ALREADY_STARTED"
                                    }
                                    """),
                                    @ExampleObject(name = "Capacity available", value = """
                                    {
                                        "title": "Waitlist rejected",
                                        "status": 409,
                                        "detail": "Event still has available capacity",
                                        "reason": "CAPACITY_AVAILABLE"
                                    }
                                    """),
                                    @ExampleObject(name = "Duplicate registration", value = """
                                    {
                                        "title": "Waitlist rejected",
                                        "status": 409,
                                        "detail": "Participant already has a confirmed registration",
                                        "reason": "DUPLICATE_REGISTRATION"
                                    }
                                    """),
                                    @ExampleObject(name = "Duplicate waitlist entry", value = """
                                    {
                                        "title": "Waitlist rejected",
                                        "status": 409,
                                        "detail": "Participant is already waiting",
                                        "reason": "DUPLICATE_WAITLIST_ENTRY"
                                    }
                                    """)
                                }))
    })
    public ResponseEntity<JoinWaitlistResponse> join(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Unique identifier of the event", example = "dce0cf2b-3519-49c2-8c97-9efe2344b646")
                    @PathVariable("eventId")
                    UUID eventId,
            @Valid @RequestBody JoinWaitlistRequest request) {
        var actorId = UUID.fromString(jwt.getSubject());
        if (!actorId.equals(request.participantId())) {
            throw new AccessDeniedException("Access denied.");
        }

        var entryId = joinWaitlistUseCase.execute(new JoinWaitlistCommand(eventId, actorId));

        var location = URI.create("/api/v1/events/" + eventId + "/waitlist/" + entryId);

        return ResponseEntity.created(location).body(new JoinWaitlistResponse(entryId));
    }

    @DeleteMapping("/{entryId}")
    @Operation(summary = "Withdraw from an event waitlist", description = """
            Only the owning PARTICIPANT may withdraw. Missing, foreign or cross-event entries return 404.

            Withdraws an active waitlist entry while preserving its history.
            Entries in terminal states cannot be withdrawn.
            """)
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Participant successfully withdrawn", content = @Content),
        @ApiResponse(
                responseCode = "400",
                description = "Invalid request identifiers",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class))),
        @ApiResponse(
                responseCode = "404",
                description = "Event or waitlist entry not found for this participant",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class))),
        @ApiResponse(
                responseCode = "409",
                description = "Waitlist withdrawal is not allowed",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class),
                                examples = @ExampleObject(name = "Withdrawal not allowed", value = """
                                {
                                    "title": "Waitlist rejected",
                                    "status": 409,
                                    "detail": "Only waiting entries can be withdrawn",
                                    "reason": "WITHDRAWAL_NOT_ALLOWED"
                                }
                                """)))
    })
    public ResponseEntity<Void> withdraw(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Unique identifier of the event") @PathVariable("eventId") UUID eventId,
            @Parameter(description = "Unique identifier of the waitlist entry") @PathVariable("entryId") UUID entryId) {

        var actorId = UUID.fromString(jwt.getSubject());
        withdrawWaitlistUseCase.execute(new WithdrawWaitlistCommand(eventId, entryId, actorId));

        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(WaitlistRejectedException.class)
    public ProblemDetail handleWaitlistRejected(WaitlistRejectedException exception) {

        var status = switch (exception.getReason()) {
            case EVENT_NOT_FOUND, WAITLIST_ENTRY_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case EVENT_NOT_OPEN,
                    EVENT_ALREADY_STARTED,
                    CAPACITY_AVAILABLE,
                    DUPLICATE_REGISTRATION,
                    DUPLICATE_WAITLIST_ENTRY,
                    WITHDRAWAL_NOT_ALLOWED -> HttpStatus.CONFLICT;
        };

        var title = switch (exception.getReason()) {
            case EVENT_NOT_FOUND -> "Event not found";
            case WAITLIST_ENTRY_NOT_FOUND -> "Waitlist entry not found";
            default -> "Waitlist rejected";
        };

        var problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());

        problem.setTitle(title);
        problem.setProperty("reason", exception.getReason().name());

        return problem;
    }
}
