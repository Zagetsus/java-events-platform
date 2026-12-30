package io.github.zagetsus.events.event.infrastructure.observability;

import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import io.github.zagetsus.events.infrastructure.observability.BusinessOperationObserver;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class EventCancellationObservability {

    public static final String OPERATION_METRIC = "events.event.cancellation.duration";

    private static final Logger LOGGER = LoggerFactory.getLogger(EventCancellationObservability.class);

    private final BusinessOperationObserver operationObserver;

    public EventCancellationObservability(MeterRegistry meterRegistry) {

        this.operationObserver = new BusinessOperationObserver(
                meterRegistry,
                LOGGER,
                OPERATION_METRIC,
                "Duration and outcome of event cancellation operations",
                "Event cancellation completed",
                EventCancellationObservability::classifyRejection);
    }

    public void observeCancellation(Runnable action) {
        operationObserver.observe("cancel", action);
    }

    private static Optional<String> classifyRejection(RuntimeException exception) {

        return switch (exception) {
            case EventCancellationRejectedException rejected ->
                Optional.of(rejected.getReason().name().toLowerCase(Locale.ROOT));

            case InvalidEventException ignored -> Optional.of("invalid_event");

            default -> Optional.empty();
        };
    }
}
