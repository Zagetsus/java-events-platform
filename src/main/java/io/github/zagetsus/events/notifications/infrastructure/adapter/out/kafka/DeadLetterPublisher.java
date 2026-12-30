package io.github.zagetsus.events.notifications.infrastructure.adapter.out.kafka;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.zagetsus.events.infrastructure.observability.MessagingMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;

public class DeadLetterPublisher {
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final Duration timeout;
    private final MeterRegistry registry;

    public DeadLetterPublisher(
            KafkaTemplate<String, String> kafka, String topic, Duration timeout, MeterRegistry registry) {
        this.registry = registry;
        this.kafka = kafka;
        this.topic = topic;
        this.timeout = timeout;
    }

    public void publish(ConsumerRecord<String, String> source, String reason) {
        var record = new ProducerRecord<>(topic, source.key(), source.value());
        record.headers().add("source-topic", source.topic().getBytes(UTF_8));
        record.headers()
                .add("source-partition", Integer.toString(source.partition()).getBytes(UTF_8));
        record.headers().add("source-offset", Long.toString(source.offset()).getBytes(UTF_8));
        record.headers().add("failure-reason", reason.getBytes(UTF_8));
        boolean acknowledged = false;
        try {
            long start = System.nanoTime();
            var result = kafka.send(record);
            long remaining = timeout.toNanos() - (System.nanoTime() - start);
            result.get(Math.max(0, remaining), TimeUnit.NANOSECONDS);
            acknowledged = true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Dead-letter send interrupted", interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Dead-letter publication unconfirmed", failure);
        } finally {
            var outcome = acknowledged ? "published" : "failed";
            MessagingMetrics.safely(() -> registry.counter("events.notifications.deadletter.total", "outcome", outcome)
                    .increment());
            var classification = switch (reason) {
                case "Unsupported version" -> "unsupported_version";
                case "Unsupported event type" -> "unsupported_type";
                case "Mismatched event key" -> "key_mismatch";
                default -> "malformed";
            };
            LoggerFactory.getLogger(DeadLetterPublisher.class)
                    .atWarn()
                    .addKeyValue("partition", source.partition())
                    .addKeyValue("offset", source.offset())
                    .addKeyValue("reason", classification)
                    .addKeyValue("outcome", outcome)
                    .log("Notification dead-letter routing");
        }
    }
}
