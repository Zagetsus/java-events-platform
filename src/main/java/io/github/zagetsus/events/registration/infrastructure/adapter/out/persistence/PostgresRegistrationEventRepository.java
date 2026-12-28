package io.github.zagetsus.events.registration.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PostgresRegistrationEventRepository implements RegistrationEventRepository {

    private final JdbcClient jdbcClient;

    public PostgresRegistrationEventRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RegistrationEvent> lockById(UUID eventId) {
        return jdbcClient
                .sql("""
                SELECT id,
                    capacity,
                    status = 'OPEN' AS is_open,
                    starts_at
                FROM events
                WHERE id = :id
                FOR UPDATE
                """)
                .param("id", eventId)
                .query((rs, _) -> new RegistrationEvent(
                        rs.getObject("id", UUID.class),
                        rs.getInt("capacity"),
                        rs.getBoolean("is_open"),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant()))
                .optional();
    }
}
