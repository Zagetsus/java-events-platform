package io.github.zagetsus.events.event.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import io.github.zagetsus.events.event.domain.exception.InvalidEventException;

public final class Event {

    private final UUID id;
    private final UUID organizerId;
    private final String title;
    private final Instant startsAt;
    private final int capacity;
    private EventStatus status;

    private Event(
            UUID id,
            UUID organizerId,
            String title,
            Instant startsAt,
            int capacity
    ) {
        this.id = id;
        this.organizerId = organizerId;
        this.title = title;
        this.startsAt = startsAt;
        this.capacity = capacity;
        this.status = EventStatus.OPEN;
    }

    public static Event create(
            UUID id,
            UUID organizerId,
            String title,
            Instant startsAt,
            int capacity,
            Instant now
    ) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(organizerId);
        Objects.requireNonNull(startsAt);
        Objects.requireNonNull(now);

        if (title == null || title.isBlank()) {
            throw new InvalidEventException(
                    "Event title must not be blank"
            );
        }

        if (capacity <= 0) {
            throw new InvalidEventException(
                    "Event capacity must be positive"
            );
        }

        if (!startsAt.isAfter(now)) {
            throw new InvalidEventException(
                    "Event must start in the future"
            );
        }

        return new Event(
                id,
                organizerId,
                title.trim(),
                startsAt,
                capacity
        );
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
}