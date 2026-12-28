package io.github.zagetsus.events.registration.infrastructure.observability;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.domain.exception.InvalidRegistrationException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RegistrationObservabilityTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RegistrationObservability observability = new RegistrationObservability(registry);

    @AfterEach
    void cleanUp() {
        registry.close();
    }

    @Test
    void shouldRecordSuccessfulRegistration() {
        var registrationId = UUID.randomUUID();

        var result = observability.observeRegistration(() -> registrationId);

        assertEquals(registrationId, result);
        assertEquals(1L, operationCount("register", "success", "none"));
    }

    @Test
    void shouldRecordRejectedRegistration() {
        var exception = new RegistrationRejectedException(Reason.CAPACITY_REACHED, "Event capacity has been reached");

        var thrown = assertThrows(
                RegistrationRejectedException.class,
                () -> observability.observeRegistration(() -> {
                    throw exception;
                }));

        assertSame(exception, thrown);
        assertEquals(1L, operationCount("register", "rejected", "capacity_reached"));
    }

    @Test
    void shouldRecordInvalidRegistration() {
        assertThrows(
                InvalidRegistrationException.class,
                () -> observability.observeRegistration(() -> {
                    throw new InvalidRegistrationException("Invalid registration");
                }));

        assertEquals(1L, operationCount("register", "rejected", "invalid_registration"));
    }

    @Test
    void shouldRecordUnexpectedFailure() {
        var exception = new IllegalStateException("Unexpected failure");

        var thrown = assertThrows(
                IllegalStateException.class,
                () -> observability.observeRegistration(() -> {
                    throw exception;
                }));

        assertSame(exception, thrown);
        assertEquals(1L, operationCount("register", "error", "internal_error"));
    }

    @Test
    void shouldRecordSuccessfulCancellation() {
        observability.observeCancellation(() -> {});

        assertEquals(1L, operationCount("cancel", "success", "none"));
    }

    @Test
    void shouldRecordAcquiredEventLock() {
        var event = new RegistrationEvent(UUID.randomUUID(), 10, true, Instant.parse("2027-01-15T14:00:00Z"));

        var result = observability.observeEventLock(() -> Optional.of(event));

        assertEquals(Optional.of(event), result);
        assertEquals(1L, lockCount("acquired"));
    }

    @Test
    void shouldRecordEventNotFound() {
        var result = observability.observeEventLock(Optional::empty);

        assertTrue(result.isEmpty());
        assertEquals(1L, lockCount("not_found"));
    }

    @Test
    void shouldRecordEventLockFailure() {
        assertThrows(
                IllegalStateException.class,
                () -> observability.observeEventLock(() -> {
                    throw new IllegalStateException("Database unavailable");
                }));

        assertEquals(1L, lockCount("error"));
    }

    private long operationCount(String operation, String outcome, String reason) {
        return registry.get(RegistrationObservability.OPERATION_METRIC)
                .tags(
                        "operation", operation,
                        "outcome", outcome,
                        "reason", reason)
                .timer()
                .count();
    }

    private long lockCount(String outcome) {
        return registry.get(RegistrationObservability.EVENT_LOCK_METRIC)
                .tag("outcome", outcome)
                .timer()
                .count();
    }
}
