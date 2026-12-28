package io.github.zagetsus.events.registration.domain.exception;

public class InvalidRegistrationException extends IllegalArgumentException {

    public InvalidRegistrationException(String message) {
        super(message);
    }
}
