package io.github.zagetsus.events.event.infrastructure.adapter.in.web;

import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.CreateEventRequest;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.CreateEventResponse;
import io.github.zagetsus.events.event.application.exception.EventNotFoundException;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.infrastructure.adapter.in.web.dto.GetEventResponse;

import java.util.UUID;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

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

    @GetMapping("/{eventId}")
    public ResponseEntity<GetEventResponse> getById(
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