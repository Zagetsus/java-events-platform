package io.github.zagetsus.events.registration.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.registration.application.port.out.RegistrationInvalidationRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.model.Registration;
import io.github.zagetsus.events.registration.domain.model.RegistrationStatus;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PostgresRegistrationRepository implements RegistrationRepository, RegistrationInvalidationRepository {

    private final JdbcClient jdbcClient;

    public PostgresRegistrationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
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

    @Override
    public Optional<Registration> findByIdAndEventId(UUID registrationId, UUID eventId) {
        return jdbcClient
                .sql("""
            SELECT id,
                   event_id,
                   participant_id,
                   registered_at,
                   status
            FROM registrations
            WHERE id = :registrationId
                AND event_id = :eventId
            """)
                .param("registrationId", registrationId)
                .param("eventId", eventId)
                .query((rs, _) -> Registration.rehydrate(
                        rs.getObject("id", UUID.class),
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("participant_id", UUID.class),
                        rs.getObject("registered_at", OffsetDateTime.class).toInstant(),
                        RegistrationStatus.valueOf(rs.getString("status"))))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateStatus(Registration registration) {
        var updatedRows = jdbcClient
                .sql("""
            UPDATE registrations
            SET status = :status
            WHERE id = :id
                AND event_id = :eventId
                AND status = 'CONFIRMED'
            """)
                .param("id", registration.getId())
                .param("eventId", registration.getEventId())
                .param("status", registration.getStatus().name())
                .update();

        if (updatedRows != 1) {
            throw new IllegalStateException("Registration status could not be updated");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelConfirmedRegistrations(UUID eventId) {
        jdbcClient.sql("""
                    UPDATE registrations
                    SET status = 'CANCELLED'
                    WHERE event_id = :eventId
                      AND status = 'CONFIRMED'
                    """).param("eventId", eventId).update();
    }
}
