package io.github.zagetsus.events.event.domain.model;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EventTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID ORGANIZER_ID = UUID.randomUUID();

    private static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");

    private static final Instant STARTS_AT = Instant.parse("2027-01-15T19:00:00Z");

    @Test
    void shouldCreateEventWithValidData() {
        var event = Event.create(EVENT_ID, ORGANIZER_ID, "Software Architecture Conference", STARTS_AT, 100, NOW);

        assertAll(
                () -> assertEquals(EVENT_ID, event.getId()),
                () -> assertEquals(ORGANIZER_ID, event.getOrganizerId()),
                () -> assertEquals("Software Architecture Conference", event.getTitle()),
                () -> assertEquals(STARTS_AT, event.getStartsAt()),
                () -> assertEquals(100, event.getCapacity()),
                () -> assertEquals(EventStatus.OPEN, event.getStatus()));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, -100})
    void shouldRejectNonPositiveCapacity(int capacity) {
        assertThrows(IllegalArgumentException.class, () -> createEvent("Conference", STARTS_AT, capacity));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void shouldRejectBlankTitle(String title) {
        assertThrows(IllegalArgumentException.class, () -> createEvent(title, STARTS_AT, 100));
    }

    @Test
    void shouldRejectEventStartingInThePast() {
        assertThrows(IllegalArgumentException.class, () -> createEvent("Conference", NOW.minusSeconds(1), 100));
    }

    @Test
    void shouldRejectEventStartingAtCurrentTime() {
        assertThrows(IllegalArgumentException.class, () -> createEvent("Conference", NOW, 100));
    }

    @Test
    void shouldCheckTheNormalizedStartAgainstTheFullCurrentTime() {
        assertThrows(IllegalArgumentException.class, () -> createEvent("Conference", NOW.plusNanos(999), 100));

        var event = createEvent("Conference", NOW.plusNanos(1999), 100);
        assertEquals(NOW.plusNanos(1000), event.getStartsAt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "🐺"})
    void shouldLimitTrimmedTitleTo255CodePoints(String character) {
        var title = character.repeat(255);
        assertEquals(title, createEvent("  " + title + "  ", STARTS_AT, 1).getTitle());
        assertThrows(IllegalArgumentException.class, () -> createEvent(title + character, STARTS_AT, 1));
    }

    @Test
    void shouldTrimEventTitle() {
        var event = createEvent("  Conference  ", STARTS_AT, 100);

        assertEquals("Conference", event.getTitle());
    }

    private Event createEvent(String title, Instant startsAt, int capacity) {
        return Event.create(EVENT_ID, ORGANIZER_ID, title, startsAt, capacity, NOW);
    }
}
