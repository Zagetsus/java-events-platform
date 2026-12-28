package io.github.zagetsus.events.registration.infrastructure.observability;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class RegistrationObservability {

    public static final String OPERATION_METRIC = "events.registration.operation.duration";
    public static final String EVENT_LOCK_METRIC = "events.registration.event.lock.duration";

    private static final Logger LOGGER = LoggerFactory.getLogger(RegistrationObservability.class);

    private final MeterRegistry meterRegistry;

    public RegistrationObservability(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public UUID observeRegistration(Supplier<UUID> action) {
        return observeOperation("register", action);
    }

    public void observeCancellation(Runnable action) {
        observeOperation("cancel", () -> {
            action.run();
            return null;
        });
    }

    private <T> T observeOperation(String operation, Supplier<T> action) {
        var sample = Timer.start(meterRegistry);

        String outcome = "error";
        String reason = "internal_error";
        RuntimeException failure = null;

        try {
            var result = action.get();

            outcome = "success";
            reason = "none";

            return result;
        } catch (RegistrationRejectedException exception) {
            outcome = "rejected";
            reason = exception.getReason().name().toLowerCase(Locale.ROOT);

            throw exception;
        } catch (InvalidRegistrationException exception) {
            outcome = "rejected";
            reason = "invalid_registration";

            throw exception;
        } catch (RuntimeException exception) {
            failure = exception;

            throw exception;
        } finally {
            var timer = Timer.builder(OPERATION_METRIC)
                    .description("Duration and outcome of registration operations")
                    .tags(
                            "operation", operation,
                            "outcome", outcome,
                            "reason", reason)
                    .register(meterRegistry);

            var duration = sample.stop(timer);

            var log = "error".equals(outcome) ? LOGGER.atError() : LOGGER.atInfo();

            if (failure != null) {
                log.setCause(failure);
            }

            log.addKeyValue("operation", operation)
                    .addKeyValue("outcome", outcome)
                    .addKeyValue("reason", reason)
                    .addKeyValue("duration_ms", TimeUnit.NANOSECONDS.toMillis(duration))
                    .log("Registration operation completed");
        }
    }

    public Optional<RegistrationEvent> observeEventLock(Supplier<Optional<RegistrationEvent>> action) {
        var sample = Timer.start(meterRegistry);

        String outcome = "error";

        try {
            var event = action.get();

            outcome = event.isPresent() ? "acquired" : "not_found";

            return event;
        } finally {
            sample.stop(Timer.builder(EVENT_LOCK_METRIC)
                    .description("Time required to retrieve and lock an event")
                    .tag("outcome", outcome)
                    .register(meterRegistry));
        }
    }
}
