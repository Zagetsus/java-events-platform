package io.github.zagetsus.events.registration.infrastructure.observability;

import io.github.zagetsus.events.infrastructure.observability.BusinessOperationObserver;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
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
    private final BusinessOperationObserver operationObserver;

    public RegistrationObservability(MeterRegistry meterRegistry) {

        this.meterRegistry = meterRegistry;

        this.operationObserver = new BusinessOperationObserver(
                meterRegistry,
                LOGGER,
                OPERATION_METRIC,
                "Duration and outcome of registration operations",
                "Registration operation completed",
                RegistrationObservability::classifyRejection);
    }

    public UUID observeRegistration(Supplier<UUID> action) {
        return operationObserver.observe("register", action);
    }

    public void observeCancellation(Runnable action) {
        operationObserver.observe("cancel", action);
    }

    private static Optional<String> classifyRejection(RuntimeException exception) {

        return switch (exception) {
            case RegistrationRejectedException rejected ->
                Optional.of(rejected.getReason().name().toLowerCase(Locale.ROOT));

            case InvalidRegistrationException ignored -> Optional.of("invalid_registration");

            default -> Optional.empty();
        };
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
