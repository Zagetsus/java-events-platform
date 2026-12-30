package io.github.zagetsus.events.notifications;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.notifications.infrastructure.adapter.out.kafka.DeadLetterPublisher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class DeadLetterPublisherTest {
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Test
    void shouldCountAcknowledgedDeadLetterOnlyAfterSendCompletes() {
        var publisher = new DeadLetterPublisher(kafka, "dead", Duration.ofSeconds(1), registry);
        var record = new ConsumerRecord<>("source", 0, 1, "key", "bad");
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any())).thenAnswer(_ -> {
            assertTrue(registry.getMeters().isEmpty());
            return CompletableFuture.completedFuture(null);
        });
        publisher.publish(record, "Unsupported version");
        assertOutcome("published");
    }

    private void assertOutcome(String outcome) {
        var counter = registry.get("events.notifications.deadletter.total").counter();
        assertEquals(1, counter.count());
        assertEquals(1, counter.getId().getTags().size());
        assertEquals(outcome, counter.getId().getTag("outcome"));
    }

    @Test
    void shouldNotRestartTimeoutAfterSendExhaustsBudget() {
        var publisher = new DeadLetterPublisher(kafka, "dead", Duration.ofMillis(1), registry);
        var pending = new CompletableFuture<SendResult<String, String>>() {
            @Override
            public SendResult<String, String> get(long timeout, TimeUnit unit) throws TimeoutException {
                assertEquals(TimeUnit.NANOSECONDS, unit);
                assertEquals(0, timeout);
                throw new TimeoutException();
            }
        };
        when(kafka.send(ArgumentMatchers.<ProducerRecord<String, String>>any())).thenAnswer(_ -> {
            // Simulate a synchronous producer block longer than the entire publication budget.
            new CountDownLatch(1).await(2, TimeUnit.MILLISECONDS);
            return pending;
        });
        var record = new ConsumerRecord<>("source", 0, 1, "key", "bad");
        var failure = assertThrows(IllegalStateException.class, () -> publisher.publish(record, "invalid"));
        assertInstanceOf(TimeoutException.class, failure.getCause());
        assertOutcome("failed");
    }
}
