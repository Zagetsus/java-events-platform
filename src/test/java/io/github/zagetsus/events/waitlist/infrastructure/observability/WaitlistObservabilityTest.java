package io.github.zagetsus.events.waitlist.infrastructure.observability;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException.Reason;
import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WaitlistObservabilityTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private final WaitlistObservability observability = new WaitlistObservability(registry);

    @AfterEach
    void cleanUp() {
        registry.close();
    }

    @Test
    void shouldRecordSuccessfulEnrollment() {

        var entryId = UUID.randomUUID();

        var result = observability.observeJoin(() -> entryId);

        assertEquals(entryId, result);
        assertEquals(1L, operationCount("join", "success", "none"));
    }

    @Test
    void shouldRecordSuccessfulWithdrawal() {

        observability.observeWithdrawal(() -> {});

        assertEquals(1L, operationCount("withdraw", "success", "none"));
    }

    @Test
    void shouldRecordRejectedEnrollment() {

        var exception = new WaitlistRejectedException(Reason.CAPACITY_AVAILABLE, "Event still has available capacity");

        var thrown = assertThrows(
                WaitlistRejectedException.class,
                () -> observability.observeJoin(() -> {
                    throw exception;
                }));

        assertSame(exception, thrown);

        assertEquals(1L, operationCount("join", "rejected", "capacity_available"));
    }

    @Test
    void shouldRecordRejectedWithdrawal() {

        assertThrows(
                WaitlistRejectedException.class,
                () -> observability.observeWithdrawal(() -> {
                    throw new WaitlistRejectedException(Reason.WITHDRAWAL_NOT_ALLOWED, "Withdrawal is not allowed");
                }));

        assertEquals(1L, operationCount("withdraw", "rejected", "withdrawal_not_allowed"));
    }

    @Test
    void shouldRecordInvalidWaitlistEntry() {

        assertThrows(
                InvalidWaitlistEntryException.class,
                () -> observability.observeJoin(() -> {
                    throw new InvalidWaitlistEntryException("Invalid waitlist entry");
                }));

        assertEquals(1L, operationCount("join", "rejected", "invalid_waitlist_entry"));
    }

    @Test
    void shouldRecordUnexpectedFailure() {

        var exception = new IllegalStateException("Database unavailable");

        var thrown = assertThrows(
                IllegalStateException.class,
                () -> observability.observeJoin(() -> {
                    throw exception;
                }));

        assertSame(exception, thrown);

        assertEquals(1L, operationCount("join", "error", "internal_error"));
    }

    @Test
    void shouldNotRecordPromotionWithoutActiveTransaction() {

        observability.recordPromotionAfterCommit();

        assertEquals(
                0.0,
                registry.get(WaitlistObservability.PROMOTION_METRIC).counter().count());
    }

    private long operationCount(String operation, String outcome, String reason) {

        return registry.get(WaitlistObservability.OPERATION_METRIC)
                .tags(
                        "operation", operation,
                        "outcome", outcome,
                        "reason", reason)
                .timer()
                .count();
    }
}
