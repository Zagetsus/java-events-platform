package io.github.zagetsus.events.registration.infrastructure.adapter.in.web;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import io.github.zagetsus.events.registration.infrastructure.adapter.in.web.dto.RegisterParticipantRequest;
import io.github.zagetsus.events.registration.infrastructure.adapter.in.web.dto.RegisterParticipantResponse;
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
@RequestMapping("/api/v1/events/{eventId}/registrations")
@Tag(name = "Registrations", description = "Participant registration operations")
public class RegistrationController {

    private final RegisterParticipantUseCase registerParticipantUseCase;
    private final CancelRegistrationUseCase cancelRegistrationUseCase;

    public RegistrationController(
            RegisterParticipantUseCase registerParticipantUseCase,
            CancelRegistrationUseCase cancelRegistrationUseCase) {
        this.registerParticipantUseCase = registerParticipantUseCase;
        this.cancelRegistrationUseCase = cancelRegistrationUseCase;
    }

    @PostMapping
    @Operation(summary = "Register a participant", description = """
        PARTICIPANT required. The participantId must match the JWT subject or the request returns 403.

        Registers a participant before an open event starts when capacity is available.

        Duplicate active registrations are not allowed.
        Waiting participants have priority over new registrations.

        Participants must explicitly join the waitlist when capacity
        has been reached.
        """)
    @ApiResponses({
        @ApiResponse(
                responseCode = "201",
                description = "Participant successfully registered",
                headers =
                        @Header(
                                name = "Location",
                                description = "URI of the created registration",
                                schema = @Schema(type = "string", format = "uri-reference")),
                content =
                        @Content(
                                mediaType = "application/json",
                                schema = @Schema(implementation = RegisterParticipantResponse.class))),
        @ApiResponse(
                responseCode = "400",
                description = "Invalid registration request",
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
                description = "Registration rejected due to a business rule",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class),
                                examples = {
                                    @ExampleObject(name = "Event not open", value = """
                                                    {
                                                        "title": "Registration rejected",
                                                        "status": 409,
                                                        "detail": "Event is not open for registrations",
                                                        "reason": "EVENT_NOT_OPEN"
                                                    }
                                                    """),
                                    @ExampleObject(name = "Event already started", value = """
                                                    {
                                                        "title": "Registration rejected",
                                                        "status": 409,
                                                        "detail": "Event has already started",
                                                        "reason": "EVENT_ALREADY_STARTED"
                                                    }
                                                    """),
                                    @ExampleObject(name = "Duplicate registration", value = """
                                                    {
                                                        "title": "Registration rejected",
                                                        "status": 409,
                                                        "detail": "Participant already has a confirmed registration",
                                                        "reason": "DUPLICATE_REGISTRATION"
                                                    }
                                                    """),
                                    @ExampleObject(name = "Capacity reached", value = """
                                                    {
                                                        "title": "Registration rejected",
                                                        "status": 409,
                                                        "detail": "Event capacity has been reached",
                                                        "reason": "CAPACITY_REACHED"
                                                    }
                                                    """),
                                    @ExampleObject(name = "Waitlist priority", value = """
                                                    {
                                                        "title": "Registration rejected",
                                                        "status": 409,
                                                        "detail": "Waiting participants have priority",
                                                        "reason": "WAITLIST_PRIORITY"
                                                    }
                                                    """)
                                }))
    })
    public ResponseEntity<RegisterParticipantResponse> register(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Unique identifier of the event", example = "dce0cf2b-3519-49c2-8c97-9efe2344b646")
                    @PathVariable("eventId")
                    UUID eventId,
            @Valid @RequestBody RegisterParticipantRequest request) {
        var actorId = UUID.fromString(jwt.getSubject());
        if (!actorId.equals(request.participantId())) {
            throw new AccessDeniedException("Access denied.");
        }

        var registrationId = registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, actorId));

        var location = URI.create("/api/v1/events/" + eventId + "/registrations/" + registrationId);

        return ResponseEntity.created(location).body(new RegisterParticipantResponse(registrationId));
    }

    @DeleteMapping("/{registrationId}")
    @Operation(summary = "Cancel a registration", description = """
        Only the owning PARTICIPANT can cancel. Missing, foreign or cross-event records return 404.

        Cancels a confirmed registration before the event starts,
        preserving registration history.

        When eligible waiting participants exist, the next participant
        is automatically promoted according to FIFO ordering.

        Cancellation and promotion are performed atomically.
        """)
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Registration successfully cancelled", content = @Content),
        @ApiResponse(
                responseCode = "400",
                description = "Invalid request identifiers",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class))),
        @ApiResponse(
                responseCode = "404",
                description = "Event or registration not found for this participant",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class))),
        @ApiResponse(
                responseCode = "409",
                description = "Registration cancellation is not allowed",
                content =
                        @Content(
                                mediaType = "application/problem+json",
                                schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<Void> cancel(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Unique identifier of the event") @PathVariable("eventId") UUID eventId,
            @Parameter(description = "Unique identifier of the registration") @PathVariable("registrationId")
                    UUID registrationId) {
        var actorId = UUID.fromString(jwt.getSubject());
        cancelRegistrationUseCase.execute(new CancelRegistrationCommand(eventId, registrationId, actorId));

        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(InvalidRegistrationException.class)
    public ProblemDetail handleInvalidRegistration(InvalidRegistrationException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());

        problem.setTitle("Invalid registration");

        return problem;
    }

    @ExceptionHandler(RegistrationRejectedException.class)
    public ProblemDetail handleRegistrationRejected(RegistrationRejectedException exception) {
        var status = switch (exception.getReason()) {
            case EVENT_NOT_FOUND, REGISTRATION_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case EVENT_NOT_OPEN,
                    EVENT_ALREADY_STARTED,
                    DUPLICATE_REGISTRATION,
                    CAPACITY_REACHED,
                    CANCELLATION_NOT_ALLOWED,
                    WAITLIST_PRIORITY -> HttpStatus.CONFLICT;
        };

        var title = switch (exception.getReason()) {
            case EVENT_NOT_FOUND -> "Event not found";
            case REGISTRATION_NOT_FOUND -> "Registration not found";
            default -> "Registration rejected";
        };

        var problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());

        problem.setTitle(title);
        problem.setProperty("reason", exception.getReason().name());

        return problem;
    }
}
