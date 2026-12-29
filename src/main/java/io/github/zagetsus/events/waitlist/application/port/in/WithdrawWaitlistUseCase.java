package io.github.zagetsus.events.waitlist.application.port.in;

public interface WithdrawWaitlistUseCase {

    void execute(WithdrawWaitlistCommand command);
}
