package io.github.zagetsus.events.registration.application.port.in;

import java.util.UUID;

public interface RegisterParticipantUseCase {

    UUID execute(RegisterParticipantCommand command);
}
