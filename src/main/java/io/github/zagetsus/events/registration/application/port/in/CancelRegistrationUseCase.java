package io.github.zagetsus.events.registration.application.port.in;

public interface CancelRegistrationUseCase {

    void execute(CancelRegistrationCommand command);
}
