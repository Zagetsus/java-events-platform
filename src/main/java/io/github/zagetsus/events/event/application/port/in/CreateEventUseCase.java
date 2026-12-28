package io.github.zagetsus.events.event.application.port.in;

import java.util.UUID;

public interface CreateEventUseCase {

    UUID execute(CreateEventCommand command);
}
