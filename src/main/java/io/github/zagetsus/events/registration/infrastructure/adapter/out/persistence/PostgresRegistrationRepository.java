package io.github.zagetsus.events.registration.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.model.Registration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PostgresRegistrationRepository implements RegistrationRepository {

    private final JdbcClient jdbcClient;

    public PostgresRegistrationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void save(Registration registration) {
        jdbcClient
                .sql("""
                INSERT INTO registrations (
                    id,
                    event_id,
                    participant_id,
                    registered_at,
                    status
                )
                VALUES (
                    :id,
                    :eventId,
                    :participantId,
                    :registeredAt,
                    :status
                )
                """)
                .param("id", registration.getId())
                .param("eventId", registration.getEventId())
                .param("participantId", registration.getParticipantId())
                .param("registeredAt", OffsetDateTime.ofInstant(registration.getRegisteredAt(), ZoneOffset.UTC))
                .param("status", registration.getStatus().name())
                .update();
    }

    @Override
    public boolean existsConfirmedRegistration(UUID eventId, UUID participantId) {
        return jdbcClient
                .sql("""
                SELECT EXISTS (
                    SELECT 1
                    FROM registrations
                    WHERE event_id = :eventId
                        AND participant_id = :participantId
                        AND status = 'CONFIRMED'
                )
                """)
                .param("eventId", eventId)
                .param("participantId", participantId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public long countConfirmedRegistrations(UUID eventId) {
        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM registrations
                WHERE event_id = :eventId
                    AND status = 'CONFIRMED'
                """).param("eventId", eventId).query(Long.class).single();
    }
}
