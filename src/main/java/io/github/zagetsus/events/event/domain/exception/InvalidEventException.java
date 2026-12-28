package io.github.zagetsus.events.event.domain.exception;

public class InvalidEventException extends IllegalArgumentException {

    public InvalidEventException(String message) {
        super(message);
    }
}
