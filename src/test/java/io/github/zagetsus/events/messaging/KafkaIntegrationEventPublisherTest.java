package io.github.zagetsus.events.messaging;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher.PublicationFailure;
import io.github.zagetsus.events.messaging.infrastructure.adapter.out.kafka.KafkaIntegrationEventPublisher;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.InterruptException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.kafka.core.KafkaTemplate;

class KafkaIntegrationEventPublisherTest {
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

    private final KafkaIntegrationEventPublisher publisher =
            new KafkaIntegrationEventPublisher(kafka, "events.integration", Duration.ofMillis(10));
    private final IntegrationEvent event =
            new IntegrationEvent(UUID.randomUUID(), UUID.randomUUID(), "event.created", 1, Instant.EPOCH, "{}");

    @Test
    void shouldBoundAcknowledgmentWait() {
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any())).thenReturn(new CompletableFuture<>());
        var failure = assertThrows(PublicationFailure.class, () -> publisher.publish(event));
        assertInstanceOf(TimeoutException.class, failure.getCause());
    }

    @Test
    void shouldReportFailedAcknowledgment() {
        var cause = new IllegalStateException("broker unavailable");
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any()))
                .thenReturn(CompletableFuture.failedFuture(cause));
        var failure = assertThrows(PublicationFailure.class, () -> publisher.publish(event));
        assertSame(cause, failure.getCause());
    }

    @Test
    void shouldPropagateProducerInterruption() {
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any())).thenAnswer(_ -> {
            throw new InterruptException("interrupted");
        });
        try {
            assertThrows(InterruptedException.class, () -> publisher.publish(event));
        } finally {
            Thread.interrupted();
        }
    }
}
