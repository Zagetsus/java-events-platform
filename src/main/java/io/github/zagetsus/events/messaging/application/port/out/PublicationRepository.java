package io.github.zagetsus.events.messaging.application.port.out;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PublicationRepository {
    record Pending(IntegrationEvent message, long attempts) {}

    Optional<Pending> lockNext(Instant now);

    void markPublished(UUID id, Instant completed);

    void scheduleRetry(UUID id, Instant completed, Instant retryAt, String error);
}
