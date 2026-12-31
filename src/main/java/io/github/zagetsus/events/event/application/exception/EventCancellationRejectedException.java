package io.github.zagetsus.events.event.application.exception;

public class EventCancellationRejectedException extends RuntimeException {

    public enum Reason {
        EVENT_NOT_FOUND,
        NOT_OWNER,
        CANCELLATION_NOT_ALLOWED
    }

    private final Reason reason;

    public EventCancellationRejectedException(Reason reason, String message) {

        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
