package io.github.zagetsus.events.waitlist.infrastructure.observability;

import io.github.zagetsus.events.infrastructure.observability.BusinessOperationObserver;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class WaitlistObservability {

    public static final String OPERATION_METRIC = "events.waitlist.operation.duration";

    public static final String PROMOTION_METRIC = "events.waitlist.promotion.total";

    private static final Logger LOGGER = LoggerFactory.getLogger(WaitlistObservability.class);

    private final BusinessOperationObserver operationObserver;
    private final Counter promotionCounter;

    public WaitlistObservability(MeterRegistry meterRegistry) {

        this.operationObserver = new BusinessOperationObserver(
                meterRegistry,
                LOGGER,
                OPERATION_METRIC,
                "Duration and outcome of waitlist operations",
                "Waitlist operation completed",
                WaitlistObservability::classifyRejection);

        this.promotionCounter = Counter.builder(PROMOTION_METRIC)
                .description("Number of committed waitlist promotions")
                .register(meterRegistry);
    }

    public UUID observeJoin(Supplier<UUID> action) {
        return operationObserver.observe("join", action);
    }

    public void observeWithdrawal(Runnable action) {
        operationObserver.observe("withdraw", action);
    }

    public void recordPromotionAfterCommit() {

        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {

            LOGGER.warn("Waitlist promotion metric skipped: no active transaction");

            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

            @Override
            public void afterCompletion(int status) {

                if (status == STATUS_COMMITTED) {

                    promotionCounter.increment();

                    LOGGER.atInfo()
                            .addKeyValue("operation", "promote")
                            .addKeyValue("outcome", "success")
                            .addKeyValue("reason", "none")
                            .log("Waitlist promotion committed");
                }
            }
        });
    }

    private static Optional<String> classifyRejection(RuntimeException exception) {

        return switch (exception) {
            case WaitlistRejectedException rejected ->
                Optional.of(rejected.getReason().name().toLowerCase(Locale.ROOT));

            case InvalidWaitlistEntryException ignored -> Optional.of("invalid_waitlist_entry");

            default -> Optional.empty();
        };
    }
}
