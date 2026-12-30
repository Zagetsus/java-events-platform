package io.github.zagetsus.events.messaging.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("outbox.publisher")
public record PublisherSettings(
        Duration pollInterval,
        int maxMessages,
        Duration publicationTimeout,
        Duration initialBackoff,
        Duration maxBackoff,
        String topic,
        int partitions,
        short replicationFactor) {

    public PublisherSettings {
        if (pollInterval.toMillis() < 1
                || maxMessages < 1
                || publicationTimeout.toMillis() < 1
                || publicationTimeout.toMillis() > Integer.MAX_VALUE
                || initialBackoff.toMillis() < 1
                || maxBackoff.compareTo(initialBackoff) < 0
                || topic.isBlank()
                || partitions < 1
                || replicationFactor < 1) {
            throw new IllegalArgumentException("Invalid outbox publisher configuration");
        }
    }
}
