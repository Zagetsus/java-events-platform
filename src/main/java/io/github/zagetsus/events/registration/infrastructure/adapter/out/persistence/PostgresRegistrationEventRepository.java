package io.github.zagetsus.events.registration.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.registration.application.port.out.RegistrationEvent;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.infrastructure.observability.RegistrationObservability;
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
    private final RegistrationObservability observability;

    public PostgresRegistrationEventRepository(JdbcClient jdbcClient, RegistrationObservability observability) {
        this.jdbcClient = jdbcClient;
        this.observability = observability;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RegistrationEvent> lockById(UUID eventId) {
        return observability.observeEventLock(() -> jdbcClient
                .sql("""
        SELECT id,
               capacity,
               status = 'OPEN' AS is_open,
               starts_at
        FROM events
        WHERE id = :eventId
        FOR UPDATE
        """)
                .param("eventId", eventId)
                .query((rs, _) -> new RegistrationEvent(
                        rs.getObject("id", UUID.class),
                        rs.getInt("capacity"),
                        rs.getBoolean("is_open"),
                        rs.getObject("starts_at", OffsetDateTime.class).toInstant()))
                .optional());
    }
}
