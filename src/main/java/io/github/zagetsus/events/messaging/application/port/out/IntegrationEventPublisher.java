package io.github.zagetsus.events.messaging.application.port.out;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;

public interface IntegrationEventPublisher {
    void publish(IntegrationEvent message) throws PublicationFailure, InterruptedException;

    class PublicationFailure extends Exception {
        public PublicationFailure(String reason, Throwable cause) {
            super(reason, cause);
        }
    }
}
