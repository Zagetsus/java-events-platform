package io.github.zagetsus.events.infrastructure.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;

public final class BusinessOperationObserver {

    private final MeterRegistry meterRegistry;
    private final Logger logger;
    private final String metricName;
    private final String metricDescription;
    private final String logMessage;
    private final Function<RuntimeException, Optional<String>> rejectionClassifier;

    public BusinessOperationObserver(
            MeterRegistry meterRegistry,
            Logger logger,
            String metricName,
            String metricDescription,
            String logMessage,
            Function<RuntimeException, Optional<String>> rejectionClassifier) {

        this.meterRegistry = meterRegistry;
        this.logger = logger;
        this.metricName = metricName;
        this.metricDescription = metricDescription;
        this.logMessage = logMessage;
        this.rejectionClassifier = rejectionClassifier;
    }

    public <T> T observe(String operation, Supplier<T> action) {
        var sample = Timer.start(meterRegistry);

        String outcome = "error";
        String reason = "internal_error";
        RuntimeException failure = null;

        try {
            var result = action.get();

            outcome = "success";
            reason = "none";

            return result;

        } catch (RuntimeException exception) {
            var rejection = rejectionClassifier.apply(exception);

            if (rejection.isPresent()) {
                outcome = "rejected";
                reason = rejection.get();
            } else {
                failure = exception;
            }

            throw exception;

        } finally {
            var timer = Timer.builder(metricName)
                    .description(metricDescription)
                    .tags(
                            "operation", operation,
                            "outcome", outcome,
                            "reason", reason)
                    .register(meterRegistry);

            var duration = sample.stop(timer);

            var log = "error".equals(outcome) ? logger.atError() : logger.atInfo();

            if (failure != null) {
                log.setCause(failure);
            }

            log.addKeyValue("operation", operation)
                    .addKeyValue("outcome", outcome)
                    .addKeyValue("reason", reason)
                    .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(duration))
                    .log(logMessage);
        }
    }

    public void observe(String operation, Runnable action) {

        observe(operation, () -> {
            action.run();
            return null;
        });
    }
}
