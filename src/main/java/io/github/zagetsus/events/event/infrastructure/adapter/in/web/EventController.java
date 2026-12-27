package io.github.zagetsus.events.event.infrastructure.adapter.in.web;

import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.CreateEventRequest;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.CreateEventResponse;
import io.github.zagetsus.events.event.application.exception.EventNotFoundException;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.GetEventResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.ExampleObject;

import java.util.UUID;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;


@Tag(
        name = "Events",
        description = "Event management operations"
)
@RestController
@RequestMapping("/api/v1/events")
public class EventController {

    private final CreateEventUseCase createEventUseCase;
    private final GetEventUseCase getEventUseCase;

    public EventController(
            CreateEventUseCase createEventUseCase,
            GetEventUseCase getEventUseCase
    ) {
        this.createEventUseCase = createEventUseCase;
        this.getEventUseCase = getEventUseCase;
    }

    @Operation(
            summary = "Create an event",
            description = """
                Creates a new event with a specified organizer,
                title, start date and maximum capacity.
                The event is initially created with OPEN status.
                """
    )
    @ApiResponse(
            responseCode = "201",
            description = "Event successfully created",
            headers = @Header(
                    name = "Location",
                    description = "URI of the created event",
                    schema = @Schema(type = "string")
            ),
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(
                            implementation = CreateEventResponse.class
                    )
            )
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event data",
            content = @Content(
                    mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = {
                            @ExampleObject(
                                    name = "Past start date",
                                    value = """
                                        {
                                            "detail": "Event must start in the future",
                                            "status": 400,
                                            "title": "Invalid event"
                                        }
                                        """
                            ),
                            @ExampleObject(
                                    name = "Invalid capacity",
                                    value = """
                                        {
                                            "detail": "Invalid request content.",
                                            "status": 400,
                                            "title": "Bad Request"
                                        }
                                        """
                            )
                    }
            )
    )
    @PostMapping
    public ResponseEntity<CreateEventResponse> create(
            @Valid @RequestBody CreateEventRequest request
    ) {
        var command = new CreateEventCommand(
                request.organizerId(),
                request.title(),
                request.startsAt(),
                request.capacity()
        );

        var eventId = createEventUseCase.execute(command);

        return ResponseEntity
                .created(URI.create("/api/v1/events/" + eventId))
                .body(new CreateEventResponse(eventId));
    }

    @Operation(
            summary = "Get an event by ID",
            description = "Retrieves the details of an existing event."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Event successfully retrieved",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(
                            implementation = GetEventResponse.class
                    )
            )
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event identifier",
            content = @Content(
                    mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(
                            name = "Invalid UUID",
                            value = """
                                {
                                    "detail": "Failed to convert 'eventId' with value: 'invalid-id'",
                                    "status": 400,
                                    "title": "Bad Request"
                                }
                                """
                    )
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Event not found",
            content = @Content(
                    mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(
                            name = "Event not found",
                            value = """
                                {
                                    "detail": "Event not found: dce0cf2b-3519-49c2-8c97-9efe2344b646",
                                    "status": 404,
                                    "title": "Event not found"
                                }
                                """
                    )
            )
    )
    @GetMapping("/{eventId}")
    public ResponseEntity<GetEventResponse> getById(
            @Parameter(
                    description = "Unique identifier of the event",
                    example = "82b15708-05d1-40ff-88fd-7f0df9012d60"
            )
            @PathVariable("eventId") UUID eventId
    ) {
        var event = getEventUseCase.execute(eventId);

        return ResponseEntity.ok(GetEventResponse.from(event));
    }

    @ExceptionHandler(InvalidEventException.class)
    public ProblemDetail handleInvalidEvent(InvalidEventException exception) {
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                exception.getMessage()
        );

        problem.setTitle("Invalid event");

        return problem;
    }

    @ExceptionHandler(EventNotFoundException.class)
    public ProblemDetail handleEventNotFound(
            EventNotFoundException exception
    ) {
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                exception.getMessage()
        );

        problem.setTitle("Event not found");

        return problem;
    }
}