package io.github.zagetsus.events.messaging.infrastructure.observability;

import io.github.zagetsus.events.infrastructure.observability.MessagingMetrics;
import io.github.zagetsus.events.infrastructure.observability.MessagingSpan;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// One instance per relay transaction, including concurrent callers.
public final class PublicationAttempt implements IntegrationEventPublisher, TransactionSynchronization {
    private static final Logger LOGGER = LoggerFactory.getLogger(PublicationAttempt.class);
    private final IntegrationEventPublisher delegate;
    private final MeterRegistry registry;
    private final long start = System.nanoTime();
    private final Tracer tracer;
    private String parent;
    private MessagingSpan span;
    private IntegrationEvent message;
    private boolean retry;
    private boolean completed;

    public PublicationAttempt(IntegrationEventPublisher delegate, MeterRegistry registry, Tracer tracer) {
        this.tracer = tracer;
        this.delegate = delegate;
        this.registry = registry;
    }

    // Only the current relay transaction can receive the selected row's parent.
    public static void attachParent(String parent) {
        if (parent != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                if (synchronization instanceof PublicationAttempt attempt) {
                    attempt.parent = parent;
                }
            }
        }
    }

    @Override
    public void publish(IntegrationEvent event) throws PublicationFailure, InterruptedException {
        message = event;
        span = MessagingSpan.publication(tracer, parent);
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
        try (var active = span) {
            if (active != null && (!committed || retry)) {
                active.failed();
            }
            recordOutcome(committed);
        }
    }

    private void recordOutcome(boolean committed) {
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
