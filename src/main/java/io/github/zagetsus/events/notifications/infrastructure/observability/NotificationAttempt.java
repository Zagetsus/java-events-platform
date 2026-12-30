package io.github.zagetsus.events.notifications.infrastructure.observability;

import io.github.zagetsus.events.infrastructure.observability.MessagingMetrics;
import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase.Outcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;

public final class NotificationAttempt implements TransactionSynchronization {
    private final MeterRegistry registry;
    private final NotificationEvent event;
    private final long start = System.nanoTime();
    private Outcome result;
    private boolean completed;

    public NotificationAttempt(MeterRegistry registry, NotificationEvent event) {
        this.registry = registry;
        this.event = event;
    }

    public void processed(Outcome outcome) {
        result = outcome;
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
        boolean success = committed && result != null;
        String outcome = success ? result.name().toLowerCase(Locale.ROOT) : "failed";
        MessagingMetrics.record(registry, "events.notifications.processing", outcome, start);
        if (!success) {
            LoggerFactory.getLogger(NotificationAttempt.class)
                    .atWarn()
                    .addKeyValue("messageId", event.messageId())
                    .addKeyValue("eventId", event.eventId())
                    .addKeyValue("reason", result == null ? "processing_failed" : "transaction_failed")
                    .log("Notification processing failed");
        }
    }
}
