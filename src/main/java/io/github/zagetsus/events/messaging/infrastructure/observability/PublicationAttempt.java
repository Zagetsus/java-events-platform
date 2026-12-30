package io.github.zagetsus.events.messaging.infrastructure.observability;

import io.github.zagetsus.events.infrastructure.observability.MessagingMetrics;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;

// One instance per relay transaction, including concurrent callers.
public final class PublicationAttempt implements IntegrationEventPublisher, TransactionSynchronization {
    private static final Logger LOGGER = LoggerFactory.getLogger(PublicationAttempt.class);
    private final IntegrationEventPublisher delegate;
    private final MeterRegistry registry;
    private final long start = System.nanoTime();
    private IntegrationEvent message;
    private boolean retry;
    private boolean completed;

    public PublicationAttempt(IntegrationEventPublisher delegate, MeterRegistry registry) {
        this.delegate = delegate;
        this.registry = registry;
    }

    @Override
    public void publish(IntegrationEvent event) throws PublicationFailure, InterruptedException {
        message = event;
        try {
            delegate.publish(event);
        } catch (PublicationFailure failure) {
            retry = true;
            throw failure;
        }
    }

    @Override
    public void afterCompletion(int status) {
        complete(status == STATUS_COMMITTED);
    }

    public void failed() {
        complete(false);
    }

    private void complete(boolean committed) {
        if (completed) {
            return;
        }
        completed = true;
        if (committed && message == null) {
            return;
        }
        String outcome = committed ? (retry ? "retry_scheduled" : "published") : "transaction_failed";
        MessagingMetrics.record(registry, "events.outbox.publication", outcome, start);
        if (!committed || retry) {
            var log = LOGGER.atWarn().addKeyValue("outcome", outcome);
            if (message != null) {
                log.addKeyValue("messageId", message.id()).addKeyValue("eventId", message.eventId());
            }
            String reason = Thread.currentThread().isInterrupted()
                    ? "interrupted"
                    : retry ? "send_failed" : "transaction_failed";
            log.addKeyValue("reason", reason)
                    .log(committed ? "Outbox publication failed, retry scheduled" : "Outbox transaction failed");
        }
    }
}
