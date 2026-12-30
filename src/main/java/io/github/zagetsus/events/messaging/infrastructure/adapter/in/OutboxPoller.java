package io.github.zagetsus.events.messaging.infrastructure.adapter.in;

import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import org.springframework.scheduling.annotation.Scheduled;

public record OutboxPoller(PublishOutboxUseCase relay, int limit) {
    @Scheduled(fixedDelayString = "${outbox.publisher.poll-interval}")
    public void poll() {
        for (int i = 0; i < limit; i++) {
            if (Thread.currentThread().isInterrupted() || !relay.publishOne()) {
                break;
            }
        }
    }
}
