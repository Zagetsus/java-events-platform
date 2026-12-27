package io.github.zagetsus.events.event.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;

import io.github.zagetsus.events.event.application.model.EventDetails;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.domain.model.EventStatus;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.ZoneOffset;

@Repository
public class PostgresEventRepository implements EventRepository, EventQueryRepository  {

    private final JdbcClient jdbcClient;

    public PostgresEventRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void save(Event event) {
        jdbcClient.sql("""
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
        return jdbcClient.sql("""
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
                        rs.getObject("starts_at", OffsetDateTime.class)
                                .toInstant(),
                        rs.getInt("capacity"),
                        EventStatus.valueOf(rs.getString("status"))
                ))
                .optional();
    }
}