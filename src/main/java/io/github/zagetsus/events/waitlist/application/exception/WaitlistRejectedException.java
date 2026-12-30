package io.github.zagetsus.events.waitlist.application.exception;

public class WaitlistRejectedException extends RuntimeException {

    public enum Reason {
        EVENT_NOT_FOUND,
        EVENT_NOT_OPEN,
        EVENT_ALREADY_STARTED,
        CAPACITY_AVAILABLE,
        DUPLICATE_REGISTRATION,
        DUPLICATE_WAITLIST_ENTRY,
        WAITLIST_ENTRY_NOT_FOUND,
        WITHDRAWAL_NOT_ALLOWED
    }

    private final Reason reason;

    public WaitlistRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
