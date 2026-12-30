package io.github.zagetsus.events.event.application.port.in;

public interface CancelEventUseCase {

    void execute(CancelEventCommand command);
}
