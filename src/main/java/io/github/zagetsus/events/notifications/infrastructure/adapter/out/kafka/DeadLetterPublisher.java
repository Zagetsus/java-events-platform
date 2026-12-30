package io.github.zagetsus.events.notifications.infrastructure.adapter.out.kafka;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;

public class DeadLetterPublisher {
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final Duration timeout;

    public DeadLetterPublisher(KafkaTemplate<String, String> kafka, String topic, Duration timeout) {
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
        try {
            long start = System.nanoTime();
            var result = kafka.send(record);
            long remaining = timeout.toNanos() - (System.nanoTime() - start);
            result.get(Math.max(0, remaining), TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Dead-letter send interrupted", interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Dead-letter publication unconfirmed", failure);
        }
    }
}
