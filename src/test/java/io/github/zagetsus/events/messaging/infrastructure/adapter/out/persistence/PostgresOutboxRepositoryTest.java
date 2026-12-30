package io.github.zagetsus.events.messaging.infrastructure.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.OutboxRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class PostgresOutboxRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;
    private UUID eventId;
    private IntegrationEvent message;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        eventId = UUID.randomUUID();

        message = new IntegrationEvent(UUID.randomUUID(), eventId, "event.created", 1, NOW, """
                {"title": "Outbox test event"}
                """);
    }

    @AfterEach
    void cleanUp() {
        jdbcClient
                .sql("DELETE FROM outbox_messages WHERE id = :id")
                .param("id", message.id())
                .update();

        jdbcClient.sql("DELETE FROM events WHERE id = :id").param("id", eventId).update();
    }

    @Test
    void shouldCommitBusinessStateAndOutboxMessageTogether() {
        transactionTemplate.executeWithoutResult(_ -> {
            insertBusinessEvent();
            outboxRepository.append(message);
        });

        assertTrue(businessEventExists());
        assertTrue(outboxMessageExists());

        assertTrue(jdbcClient
                .sql("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM outbox_messages
                            WHERE id = :id
                              AND event_id = :eventId
                              AND event_type = :eventType
                              AND event_version = :eventVersion
                              AND occurred_at = :occurredAt
                              AND payload ->> 'title' = :title
                              AND published_at IS NULL
                        )
                        """)
                .param("id", message.id())
                .param("eventId", message.eventId())
                .param("eventType", message.type())
                .param("eventVersion", message.version())
                .param("occurredAt", NOW.atOffset(ZoneOffset.UTC))
                .param("title", "Outbox test event")
                .query(Boolean.class)
                .single());
    }

    @Test
    void shouldRollbackBusinessStateAndOutboxMessageTogether() {
        assertThrows(
                IllegalStateException.class,
                () -> transactionTemplate.executeWithoutResult(_ -> {
                    insertBusinessEvent();
                    outboxRepository.append(message);

                    throw new IllegalStateException("Simulated transaction failure");
                }));

        assertFalse(businessEventExists());
        assertFalse(outboxMessageExists());
    }

    @Test
    void shouldRejectAppendWithoutActiveTransaction() {
        assertThrows(IllegalTransactionStateException.class, () -> outboxRepository.append(message));

        assertFalse(outboxMessageExists());
    }

    @Test
    void shouldRollbackTransactionWhenMessageIdentifierIsDuplicated() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> transactionTemplate.executeWithoutResult(_ -> {
                    insertBusinessEvent();
                    outboxRepository.append(message);
                    outboxRepository.append(message);
                }));

        assertFalse(businessEventExists());
        assertFalse(outboxMessageExists());
    }

    @Test
    void shouldRollbackTransactionWhenPayloadIsNotJsonObject() {
        var invalidMessage = new IntegrationEvent(message.id(), eventId, message.type(), message.version(), NOW, "[]");

        assertThrows(
                DataIntegrityViolationException.class,
                () -> transactionTemplate.executeWithoutResult(_ -> {
                    insertBusinessEvent();
                    outboxRepository.append(invalidMessage);
                }));

        assertFalse(businessEventExists());
        assertFalse(outboxMessageExists());
    }

    private void insertBusinessEvent() {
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
                .param("id", eventId)
                .param("organizerId", UUID.randomUUID())
                .param("title", "Outbox test event")
                .param("startsAt", NOW.plusSeconds(3600).atOffset(ZoneOffset.UTC))
                .param("capacity", 10)
                .param("status", "OPEN")
                .update();
    }

    private boolean businessEventExists() {
        return jdbcClient
                .sql("SELECT EXISTS (SELECT 1 FROM events WHERE id = :id)")
                .param("id", eventId)
                .query(Boolean.class)
                .single();
    }

    private boolean outboxMessageExists() {
        return jdbcClient
                .sql("SELECT EXISTS (SELECT 1 FROM outbox_messages WHERE id = :id)")
                .param("id", message.id())
                .query(Boolean.class)
                .single();
    }
}
