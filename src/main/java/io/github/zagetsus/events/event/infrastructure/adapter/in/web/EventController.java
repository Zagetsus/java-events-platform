package io.github.zagetsus.events.event.infrastructure.adapter.in.web;

import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException;
import io.github.zagetsus.events.event.application.exception.EventNotFoundException;
import io.github.zagetsus.events.event.application.port.in.CancelEventCommand;
import io.github.zagetsus.events.event.application.port.in.CancelEventUseCase;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.CreateEventRequest;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.CreateEventResponse;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.GetEventResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Events", description = "Event management operations")
@RestController
@RequestMapping("/api/v1/events")
public class EventController {

    private final CreateEventUseCase createEventUseCase;
    private final GetEventUseCase getEventUseCase;
    private final CancelEventUseCase cancelEventUseCase;

    public EventController(
            CreateEventUseCase createEventUseCase,
            GetEventUseCase getEventUseCase,
            CancelEventUseCase cancelEventUseCase) {
        this.createEventUseCase = createEventUseCase;
        this.getEventUseCase = getEventUseCase;
        this.cancelEventUseCase = cancelEventUseCase;
    }

    @Operation(summary = "Create an event", description = """
                    ORGANIZER required. The organizerId must match the JWT subject or the request returns 403.

                    Creates a new event for the authenticated organizer with a
                    title, start date and maximum capacity.
                    The event is initially created with OPEN status.
                    """)
    @ApiResponse(
            responseCode = "201",
            description = "Event successfully created",
            headers =
                    @Header(
                            name = "Location",
                            description = "URI of the created event",
                            schema = @Schema(type = "string")),
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = CreateEventResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event data",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = {
                                @ExampleObject(name = "Past start date", value = """
                                            {
                                                "detail": "Event must start in the future",
                                                "status": 400,
                                                "title": "Invalid event"
                                            }
                                            """),
                                @ExampleObject(name = "Invalid capacity", value = """
                                            {
                                                "detail": "Invalid request content.",
                                                "status": 400,
                                                "title": "Bad Request"
                                            }
                                            """)
                            }))
    @PostMapping
    public ResponseEntity<CreateEventResponse> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateEventRequest request) {
        var actorId = UUID.fromString(jwt.getSubject());
        if (!actorId.equals(request.organizerId())) {
            throw new AccessDeniedException("Access denied.");
        }

        var command = new CreateEventCommand(actorId, request.title(), request.startsAt(), request.capacity());

        var eventId = createEventUseCase.execute(command);

        return ResponseEntity.created(URI.create("/api/v1/events/" + eventId)).body(new CreateEventResponse(eventId));
    }

    @Operation(summary = "Get an event by ID", description = "Retrieves the details of an existing event.")
    @ApiResponse(
            responseCode = "200",
            description = "Event successfully retrieved",
            content =
                    @Content(mediaType = "application/json", schema = @Schema(implementation = GetEventResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event identifier",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "Invalid UUID", value = """
                                    {
                                        "detail": "Failed to convert 'eventId' with value: 'invalid-id'",
                                        "status": 400,
                                        "title": "Bad Request"
                                    }
                                    """)))
    @ApiResponse(
            responseCode = "404",
            description = "Event not found",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "Event not found", value = """
                                    {
                                        "detail": "Event not found: dce0cf2b-3519-49c2-8c97-9efe2344b646",
                                        "status": 404,
                                        "title": "Event not found"
                                    }
                                    """)))
    @GetMapping("/{eventId}")
    public ResponseEntity<GetEventResponse> getById(
            @Parameter(description = "Unique identifier of the event", example = "82b15708-05d1-40ff-88fd-7f0df9012d60")
                    @PathVariable("eventId")
                    UUID eventId) {
        var event = getEventUseCase.execute(eventId);

        return ResponseEntity.ok(GetEventResponse.from(event));
    }

    @Operation(summary = "Cancel an event", description = """
        Only the owning ORGANIZER may cancel. A different organizer receives 403.

        Cancels an open event and invalidates its active participation.

        Confirmed registrations are cancelled and waiting entries
        are invalidated without promoting participants.

        All changes are performed atomically.
        """)
    @ApiResponse(responseCode = "204", description = "Event successfully cancelled", content = @Content)
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event identifier",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Event not found",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(
            responseCode = "409",
            description = "Event cancellation is not allowed",
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "Cancellation not allowed", value = """
                        {
                            "title": "Event cancellation rejected",
                            "status": 409,
                            "detail": "Only open events can be cancelled",
                            "reason": "CANCELLATION_NOT_ALLOWED"
                        }
                        """)))
    @PostMapping("/{eventId}/cancel")
    public ResponseEntity<Void> cancel(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Unique identifier of the event") @PathVariable("eventId") UUID eventId) {

        var actorId = UUID.fromString(jwt.getSubject());
        cancelEventUseCase.execute(new CancelEventCommand(eventId, actorId));

        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(InvalidEventException.class)
    public ProblemDetail handleInvalidEvent(InvalidEventException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());

        problem.setTitle("Invalid event");

        return problem;
    }

    @ExceptionHandler(EventNotFoundException.class)
    public ProblemDetail handleEventNotFound(EventNotFoundException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());

        problem.setTitle("Event not found");

        return problem;
    }

    @ExceptionHandler(EventCancellationRejectedException.class)
    public ProblemDetail handleEventCancellationRejected(EventCancellationRejectedException exception) {

        var status = switch (exception.getReason()) {
            case EVENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case NOT_OWNER -> HttpStatus.FORBIDDEN;
            case CANCELLATION_NOT_ALLOWED -> HttpStatus.CONFLICT;
        };

        var title = switch (exception.getReason()) {
            case EVENT_NOT_FOUND -> "Event not found";
            case NOT_OWNER -> "Forbidden";
            case CANCELLATION_NOT_ALLOWED -> "Event cancellation rejected";
        };

        var problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());

        problem.setTitle(title);
        problem.setProperty("reason", exception.getReason().name());

        return problem;
    }
}
