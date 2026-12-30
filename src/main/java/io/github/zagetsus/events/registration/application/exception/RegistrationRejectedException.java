package io.github.zagetsus.events.registration.application.exception;

public class RegistrationRejectedException extends RuntimeException {

    public enum Reason {
        EVENT_NOT_FOUND,
        EVENT_NOT_OPEN,
        EVENT_ALREADY_STARTED,
        DUPLICATE_REGISTRATION,
        CAPACITY_REACHED,
        REGISTRATION_NOT_FOUND,
        CANCELLATION_NOT_ALLOWED,
        WAITLIST_PRIORITY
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
