package io.github.zagetsus.events.waitlist.application.port.in;

import java.util.UUID;

public interface JoinWaitlistUseCase {

    UUID execute(JoinWaitlistCommand command);
}
