package io.github.zagetsus.events.messaging.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.PublicationRepository;
import io.github.zagetsus.events.messaging.infrastructure.observability.PublicationAttempt;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class PostgresPublicationRepository implements PublicationRepository {
    private final JdbcClient jdbc;

    public PostgresPublicationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Pending> lockNext(Instant now) {
        return jdbc.sql("""
                SELECT id, event_id, event_type, event_version, occurred_at, payload, attempt_count, traceparent
                FROM outbox_messages m
                WHERE m.published_at IS NULL
                  AND (m.next_attempt_at IS NULL OR m.next_attempt_at <= :now)
                  AND NOT EXISTS (
                      SELECT 1 FROM outbox_messages earlier
                      WHERE earlier.event_id = m.event_id
                        AND earlier.published_at IS NULL
                        AND earlier.outbox_sequence < m.outbox_sequence
                  )
                ORDER BY m.outbox_sequence
                LIMIT 1 FOR UPDATE OF m SKIP LOCKED
                """)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .query((rs, _) -> {
                    PublicationAttempt.attachParent(rs.getString("traceparent"));
                    return new Pending(
                            new IntegrationEvent(
                                    rs.getObject("id", UUID.class),
                                    rs.getObject("event_id", UUID.class),
                                    rs.getString("event_type"),
                                    rs.getInt("event_version"),
                                    rs.getObject("occurred_at", OffsetDateTime.class)
                                            .toInstant(),
                                    rs.getString("payload")),
                            rs.getLong("attempt_count"));
                })
                .optional();
    }

    @Override
    public void markPublished(UUID id, Instant completed) {
        recordOutcome(id, completed, null, null);
    }

    @Override
    public void scheduleRetry(UUID id, Instant completed, Instant retryAt, String error) {
        recordOutcome(id, completed, retryAt, error);
    }

    private void recordOutcome(UUID id, Instant completed, Instant retryAt, String error) {
        var time = completed.atOffset(ZoneOffset.UTC);
        int changed = jdbc.sql("""
                UPDATE outbox_messages
                SET attempt_count = attempt_count + 1, last_attempt_at = :completed,
                    published_at = :published, next_attempt_at = :next, last_error = :error
                WHERE id = :id AND published_at IS NULL
                """)
                .param("completed", time)
                .param("published", retryAt == null ? time : null)
                .param("next", retryAt == null ? null : retryAt.atOffset(ZoneOffset.UTC))
                .param("error", error)
                .param("id", id)
                .update();
        if (changed != 1) {
            throw new IllegalStateException("Outbox row no longer pending: " + id);
        }
    }
}
