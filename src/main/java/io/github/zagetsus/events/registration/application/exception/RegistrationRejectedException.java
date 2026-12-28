package io.github.zagetsus.events.registration.application.exception;

public class RegistrationRejectedException extends RuntimeException {

    public enum Reason {
        EVENT_NOT_FOUND,
        EVENT_NOT_OPEN,
        DUPLICATE_REGISTRATION,
        CAPACITY_REACHED
    }

    private final Reason reason;

    public RegistrationRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
