package io.github.zagetsus.events.waitlist.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.zagetsus.events.waitlist.domain.exception.InvalidWaitlistEntryException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class WaitlistEntryTest {

    private final UUID eventId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();
    private final Instant joinedAt = Instant.parse("2026-12-29T12:00:00Z");

    @Test
    void shouldCreateWaitingEntry() {
        var entry = createEntry();

        assertNotNull(entry.id());
        assertEquals(eventId, entry.eventId());
        assertEquals(participantId, entry.participantId());
        assertEquals(joinedAt, entry.joinedAt());
        assertEquals(WaitlistStatus.WAITING, entry.status());
        assertTrue(entry.isWaiting());
    }

    @Test
    void shouldPromoteWaitingEntry() {
        var entry = createEntry();

        entry.promote();

        assertEquals(WaitlistStatus.PROMOTED, entry.status());
        assertFalse(entry.isWaiting());
    }

    @Test
    void shouldWithdrawWaitingEntry() {
        var entry = createEntry();

        entry.withdraw();

        assertEquals(WaitlistStatus.WITHDRAWN, entry.status());
        assertFalse(entry.isWaiting());
    }

    @Test
    void shouldInvalidateWaitingEntry() {
        var entry = createEntry();

        entry.invalidate();

        assertEquals(WaitlistStatus.INVALIDATED, entry.status());
        assertFalse(entry.isWaiting());
    }

    @ParameterizedTest
    @EnumSource(
            value = WaitlistStatus.class,
            names = {"PROMOTED", "WITHDRAWN", "INVALIDATED"})
    void shouldPreventTransitionsFromTerminalStates(WaitlistStatus status) {
        var entry = WaitlistEntry.rehydrate(UUID.randomUUID(), eventId, participantId, joinedAt, status);

        assertThrows(InvalidWaitlistEntryException.class, entry::promote);

        assertThrows(InvalidWaitlistEntryException.class, entry::withdraw);

        assertThrows(InvalidWaitlistEntryException.class, entry::invalidate);

        assertEquals(status, entry.status());
    }

    @ParameterizedTest
    @EnumSource(WaitlistStatus.class)
    void shouldRehydrateEntryPreservingItsState(WaitlistStatus status) {
        var id = UUID.randomUUID();

        var entry = WaitlistEntry.rehydrate(id, eventId, participantId, joinedAt, status);

        assertEquals(id, entry.id());
        assertEquals(eventId, entry.eventId());
        assertEquals(participantId, entry.participantId());
        assertEquals(joinedAt, entry.joinedAt());
        assertEquals(status, entry.status());
    }

    @Test
    void shouldRejectEntryWithoutEventId() {
        assertThrows(InvalidWaitlistEntryException.class, () -> WaitlistEntry.join(null, participantId, joinedAt));
    }

    @Test
    void shouldRejectEntryWithoutParticipantId() {
        assertThrows(InvalidWaitlistEntryException.class, () -> WaitlistEntry.join(eventId, null, joinedAt));
    }

    @Test
    void shouldRejectEntryWithoutJoinTimestamp() {
        assertThrows(InvalidWaitlistEntryException.class, () -> WaitlistEntry.join(eventId, participantId, null));
    }

    @Test
    void shouldRejectRehydrationWithoutId() {
        assertThrows(
                InvalidWaitlistEntryException.class,
                () -> WaitlistEntry.rehydrate(null, eventId, participantId, joinedAt, WaitlistStatus.WAITING));
    }

    @Test
    void shouldRejectRehydrationWithoutStatus() {
        assertThrows(
                InvalidWaitlistEntryException.class,
                () -> WaitlistEntry.rehydrate(UUID.randomUUID(), eventId, participantId, joinedAt, null));
    }

    private WaitlistEntry createEntry() {
        return WaitlistEntry.join(eventId, participantId, joinedAt);
    }
}
