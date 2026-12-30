package io.github.zagetsus.events.messaging.application.port.out;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;

public interface OutboxRepository {

    void append(IntegrationEvent event);
}
