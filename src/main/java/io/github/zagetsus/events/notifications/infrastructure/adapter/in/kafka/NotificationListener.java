package io.github.zagetsus.events.notifications.infrastructure.adapter.in.kafka;

import io.github.zagetsus.events.infrastructure.observability.MessagingSpan;
import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
import io.github.zagetsus.events.notifications.infrastructure.adapter.out.kafka.DeadLetterPublisher;
import io.opentelemetry.api.trace.Tracer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;

public class NotificationListener {
    private final Tracer tracer;
    private final NotificationEventDecoder decoder = new NotificationEventDecoder();
    private final ProcessNotificationUseCase processor;
    private final DeadLetterPublisher deadLetters;

    public NotificationListener(ProcessNotificationUseCase processor, DeadLetterPublisher deadLetters, Tracer tracer) {
        this.tracer = tracer;
        this.processor = processor;
        this.deadLetters = deadLetters;
    }

    @KafkaListener(
            id = "notifications",
            topics = "${outbox.publisher.topic}",
            groupId = "${notifications.group-id}",
            containerFactory = "notificationListenerFactory",
            properties = {"enable.auto.commit=false", "auto.offset.reset=earliest"})
    public void receive(ConsumerRecord<String, String> record) {
        try (var span = MessagingSpan.notification(tracer, record.headers())) {
            try {
                process(record);
            } catch (RuntimeException failure) {
                span.failed();
                throw failure;
            }
        }
    }

    private void process(ConsumerRecord<String, String> record) {
        NotificationEvent event;
        try {
            event = decoder.decode(record.key(), record.value());
        } catch (IllegalArgumentException invalid) {
            deadLetters.publish(record, invalid.getMessage());
            return;
        }

        processor.process(event);
    }
}
