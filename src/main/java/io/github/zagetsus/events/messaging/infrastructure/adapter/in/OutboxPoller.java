package io.github.zagetsus.events.messaging.infrastructure.adapter.in;

import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import io.github.zagetsus.events.messaging.infrastructure.observability.OutboxBacklog;
import org.springframework.scheduling.annotation.Scheduled;

public record OutboxPoller(PublishOutboxUseCase relay, int limit, OutboxBacklog backlog) {
    @Scheduled(fixedDelayString = "${outbox.publisher.poll-interval}")
    public void poll() {
        if (!Thread.currentThread().isInterrupted()) {
            backlog.refreshIfDue();
        }
        for (int i = 0; i < limit; i++) {
            if (Thread.currentThread().isInterrupted() || !relay.publishOne()) {
                break;
            }
        }
    }
}
