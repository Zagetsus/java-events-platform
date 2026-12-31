package io.github.zagetsus.events.messaging.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.infrastructure.observability.MessagingSpan;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.OutboxRepository;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PostgresOutboxRepository implements OutboxRepository {

    private final JdbcClient jdbcClient;

    public PostgresOutboxRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(IntegrationEvent event) {
        jdbcClient
                .sql("""
                        INSERT INTO outbox_messages (
                            id,
                            event_id,
                            event_type,
                            event_version,
                            occurred_at,
                            payload, traceparent
                        )
                        VALUES (
                            :id,
                            :eventId,
                            :eventType,
                            :eventVersion,
                            :occurredAt,
                            CAST(:payload AS jsonb), :traceparent
                        )
                        """)
                .param("id", event.id())
                .param("eventId", event.eventId())
                .param("eventType", event.type())
                .param("eventVersion", event.version())
                .param("occurredAt", event.occurredAt().atOffset(ZoneOffset.UTC))
                .param("payload", event.payload())
                .param("traceparent", MessagingSpan.currentParent())
                .update();
    }
}
