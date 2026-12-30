package io.github.zagetsus.events.event.infrastructure.observability;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException;
import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException.Reason;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class EventCancellationObservabilityTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private final EventCancellationObservability observability = new EventCancellationObservability(registry);

    @AfterEach
    void cleanUp() {
        registry.close();
    }

    @Test
    void shouldRecordSuccessfulCancellation() {

        observability.observeCancellation(() -> {});

        assertEquals(1L, operationCount("success", "none"));
    }

    @ParameterizedTest
    @EnumSource(Reason.class)
    void shouldRecordRejectedCancellation(Reason reason) {

        var exception = new EventCancellationRejectedException(reason, "Event cancellation rejected");

        var thrown = assertThrows(
                EventCancellationRejectedException.class,
                () -> observability.observeCancellation(() -> {
                    throw exception;
                }));

        assertSame(exception, thrown);

        assertEquals(1L, operationCount("rejected", reason.name().toLowerCase(Locale.ROOT)));
    }

    @Test
    void shouldRecordInvalidEvent() {

        assertThrows(
                InvalidEventException.class,
                () -> observability.observeCancellation(() -> {
                    throw new InvalidEventException("Invalid event");
                }));

        assertEquals(1L, operationCount("rejected", "invalid_event"));
    }

    @Test
    void shouldRecordUnexpectedFailure() {

        var exception = new IllegalStateException("Unexpected failure");

        var thrown = assertThrows(
                IllegalStateException.class,
                () -> observability.observeCancellation(() -> {
                    throw exception;
                }));

        assertSame(exception, thrown);

        assertEquals(1L, operationCount("error", "internal_error"));
    }

    private long operationCount(String outcome, String reason) {

        return registry.get(EventCancellationObservability.OPERATION_METRIC)
                .tags(
                        "operation", "cancel",
                        "outcome", outcome,
                        "reason", reason)
                .timer()
                .count();
    }
}
