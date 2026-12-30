package io.github.zagetsus.events.event.domain.model;

import io.github.zagetsus.events.event.domain.exception.InvalidEventException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

public final class Event {

    public static final int MAX_TITLE_LENGTH = 255;

    private final UUID id;
    private final UUID organizerId;
    private final String title;
    private final Instant startsAt;
    private final int capacity;
    private EventStatus status;

    private Event(UUID id, UUID organizerId, String title, Instant startsAt, int capacity, EventStatus status) {

        this.id = id;
        this.organizerId = organizerId;
        this.title = title;
        this.startsAt = startsAt;
        this.capacity = capacity;
        this.status = status;
    }

    public static Event create(UUID id, UUID organizerId, String title, Instant startsAt, int capacity, Instant now) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(organizerId);
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(now);

        var normalizedStart = startsAt.truncatedTo(ChronoUnit.MICROS);
        var normalizedTitle = title == null ? "" : title.trim();
        if (normalizedTitle.isBlank()) {
            throw new InvalidEventException("Event title must not be blank");
        }

        if (normalizedTitle.codePointCount(0, normalizedTitle.length()) > MAX_TITLE_LENGTH) {
            throw new InvalidEventException("Event title must not exceed " + MAX_TITLE_LENGTH + " Unicode code points");
        }

        if (capacity <= 0) {
            throw new InvalidEventException("Event capacity must be positive");
        }

        if (!normalizedStart.isAfter(now)) {
            throw new InvalidEventException("Event must start in the future");
        }

        return new Event(id, organizerId, normalizedTitle, normalizedStart, capacity, EventStatus.OPEN);
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizerId() {
        return organizerId;
    }

    public String getTitle() {
        return title;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public int getCapacity() {
        return capacity;
    }

    public EventStatus getStatus() {
        return status;
    }

    public static Event rehydrate(
            UUID id, UUID organizerId, String title, Instant startsAt, int capacity, EventStatus status) {

        return new Event(
                Objects.requireNonNull(id),
                Objects.requireNonNull(organizerId),
                Objects.requireNonNull(title),
                Objects.requireNonNull(startsAt),
                capacity,
                Objects.requireNonNull(status));
    }

    public void cancel() {
        if (status != EventStatus.OPEN) {
            throw new InvalidEventException("Only open events can be cancelled");
        }

        this.status = EventStatus.CANCELLED;
    }
}
