package io.github.zagetsus.events.event.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.event.application.model.EventDetails;
import io.github.zagetsus.events.event.application.port.out.EventCancellationRepository;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.event.domain.model.EventStatus;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PostgresEventRepository implements EventRepository, EventQueryRepository, EventCancellationRepository {

    private final JdbcClient jdbcClient;

    public PostgresEventRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Event event) {
        jdbcClient
                .sql("""
                INSERT INTO events (
                    id,
                    organizer_id,
                    title,
                    starts_at,
                    capacity,
                    status
                )
                VALUES (
                    :id,
                    :organizerId,
                    :title,
                    :startsAt,
                    :capacity,
                    :status
                )
                """)
                .param("id", event.getId())
                .param("organizerId", event.getOrganizerId())
                .param("title", event.getTitle())
                .param("startsAt", event.getStartsAt().atOffset(ZoneOffset.UTC))
                .param("capacity", event.getCapacity())
                .param("status", event.getStatus().name())
                .update();
    }

    @Override
    public Optional<EventDetails> findById(UUID eventId) {
        return jdbcClient
                .sql("""
            SELECT id,
                   organizer_id,
                   title,
                   starts_at,
                   capacity,
                   status
            FROM events
            WHERE id = :id
            """)
                .param("id", eventId)
                .query((rs, _) -> new EventDetails(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organizer_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
                        rs.getInt("capacity"),
                        EventStatus.valueOf(rs.getString("status"))))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Event> lockById(UUID eventId) {
        return jdbcClient
                .sql("""
                    SELECT id,
                           organizer_id,
                           title,
                           starts_at,
                           capacity,
                           status
                    FROM events
                    WHERE id = :eventId
                    FOR UPDATE
                    """)
                .param("eventId", eventId)
                .query((rs, _) -> Event.rehydrate(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organizer_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
                        rs.getInt("capacity"),
                        EventStatus.valueOf(rs.getString("status"))))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateStatus(Event event) {
        var updatedRows = jdbcClient
                .sql("""
                    UPDATE events
                    SET status = :status
                    WHERE id = :eventId
                      AND status = 'OPEN'
                    """)
                .param("status", event.getStatus().name())
                .param("eventId", event.getId())
                .update();

        if (updatedRows != 1) {
            throw new IllegalStateException("Event status could not be updated");
        }
    }
}
