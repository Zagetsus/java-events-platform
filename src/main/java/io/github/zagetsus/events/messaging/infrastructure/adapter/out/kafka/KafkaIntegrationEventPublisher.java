package io.github.zagetsus.events.messaging.infrastructure.adapter.out.kafka;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.common.errors.InterruptException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

public class KafkaIntegrationEventPublisher implements IntegrationEventPublisher {
    private static final Logger LOGGER = LoggerFactory.getLogger(KafkaIntegrationEventPublisher.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final Duration timeout;

    public KafkaIntegrationEventPublisher(KafkaTemplate<String, String> kafka, String topic, Duration timeout) {
        this.kafka = kafka;
        this.topic = topic;
        this.timeout = timeout;
    }

    @Override
    public void publish(IntegrationEvent message) throws PublicationFailure, InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
        try {
            var body = MAPPER.createObjectNode();
            body.put("id", message.id().toString());
            body.put("eventId", message.eventId().toString());
            body.put("type", message.type());
            body.put("version", message.version());
            body.put("occurredAt", message.occurredAt().toString());
            body.set("payload", MAPPER.readTree(message.payload()));
            var json = MAPPER.writeValueAsString(body);

            long start = System.nanoTime();
            var result = kafka.send(topic, message.eventId().toString(), json);
            long remaining = timeout.toNanos() - (System.nanoTime() - start);
            result.get(Math.max(0, remaining), TimeUnit.NANOSECONDS);
        } catch (ExecutionException | TimeoutException | RuntimeException failure) {
            Throwable cause = failure;
            while (cause != null) {
                if (cause instanceof InterruptedException || cause instanceof InterruptException) {
                    throw new InterruptedException("Kafka publication interrupted");
                }
                cause = cause.getCause();
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            var reason = failure instanceof ExecutionException ? failure.getCause() : failure;
            LOGGER.warn("Outbox publication failed for {}", message.id(), failure);
            throw new PublicationFailure(reason.getClass().getSimpleName(), reason);
        }
    }
}
