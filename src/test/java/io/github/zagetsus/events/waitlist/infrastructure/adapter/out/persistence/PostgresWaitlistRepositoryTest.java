package io.github.zagetsus.events.waitlist.infrastructure.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class PostgresWaitlistRepositoryTest {

    @Autowired
    private WaitlistRepository repository;

    @Autowired
    private JdbcClient jdbcClient;

    private final UUID eventId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();

    private final Instant joinedAt = Instant.parse("2026-12-29T12:00:00Z");

    @BeforeEach
    void setUp() {
        jdbcClient
                .sql("""
                    INSERT INTO events (
                        id,
                        organizer_id,
                        title,
                        capacity,
                        starts_at,
                        status
                    )
                    VALUES (
                        :id,
                        :organizerId,
                        'Waitlist test event',
                        10,
                        CURRENT_TIMESTAMP + INTERVAL '1 day',
                        'OPEN'
                    )
                    """)
                .param("id", eventId)
                .param("organizerId", UUID.randomUUID())
                .update();
    }

    @Test
    void shouldPersistAndRetrieveWaitlistEntry() {
        var entry = createEntry(participantId);

        repository.save(entry);

        var persisted = repository.findByIdAndEventId(entry.id(), eventId).orElseThrow();

        assertEquals(entry.id(), persisted.id());
        assertEquals(eventId, persisted.eventId());
        assertEquals(participantId, persisted.participantId());
        assertEquals(joinedAt, persisted.joinedAt());
        assertEquals(WaitlistStatus.WAITING, persisted.status());
    }

    @Test
    void shouldDetectExistingWaitingEntry() {
        assertFalse(repository.existsWaitingEntry(eventId, participantId));

        repository.save(createEntry(participantId));

        assertTrue(repository.existsWaitingEntry(eventId, participantId));
    }

    @Test
    void shouldPreventDuplicateWaitingEntries() {
        repository.save(createEntry(participantId));

        assertThrows(DataIntegrityViolationException.class, () -> repository.save(createEntry(participantId)));
    }

    @Test
    void shouldAllowRejoiningAfterWithdrawal() {
        var entry = createEntry(participantId);

        repository.save(entry);

        entry.withdraw();

        assertTrue(repository.updateStatus(entry));

        repository.save(createEntry(participantId));

        assertTrue(repository.existsWaitingEntry(eventId, participantId));
    }

    @Test
    void shouldSelectOldestEntryWhenTimestampsAreEqual() {
        var first = createEntry(UUID.randomUUID());
        var second = createEntry(UUID.randomUUID());
        var third = createEntry(UUID.randomUUID());

        repository.save(first);
        repository.save(second);
        repository.save(third);

        var oldest = repository.findOldestWaitingEntry(eventId).orElseThrow();

        assertEquals(first.id(), oldest.id());
    }

    @Test
    void shouldIgnoreTerminalEntriesWhenSelectingNextParticipant() {
        var first = createEntry(UUID.randomUUID());
        var second = createEntry(UUID.randomUUID());
        var third = createEntry(UUID.randomUUID());
        var fourth = createEntry(UUID.randomUUID());

        repository.save(first);
        repository.save(second);
        repository.save(third);
        repository.save(fourth);

        first.promote();
        second.withdraw();
        third.invalidate();

        assertTrue(repository.updateStatus(first));
        assertTrue(repository.updateStatus(second));
        assertTrue(repository.updateStatus(third));

        var next = repository.findOldestWaitingEntry(eventId).orElseThrow();

        assertEquals(fourth.id(), next.id());
    }

    @Test
    void shouldNotOverwriteTerminalStatus() {
        var entry = createEntry(participantId);

        repository.save(entry);

        var first = repository.findByIdAndEventId(entry.id(), eventId).orElseThrow();

        var second = repository.findByIdAndEventId(entry.id(), eventId).orElseThrow();

        first.promote();
        second.withdraw();

        assertTrue(repository.updateStatus(first));
        assertFalse(repository.updateStatus(second));

        var persisted = repository.findByIdAndEventId(entry.id(), eventId).orElseThrow();

        assertEquals(WaitlistStatus.PROMOTED, persisted.status());
    }

    @Test
    void shouldNotFindEntryUsingAnotherEventId() {
        var entry = createEntry(participantId);

        repository.save(entry);

        assertTrue(repository.findByIdAndEventId(entry.id(), UUID.randomUUID()).isEmpty());
    }

    @Test
    void shouldReturnEmptyWhenWaitlistHasNoWaitingEntries() {
        assertTrue(repository.findOldestWaitingEntry(eventId).isEmpty());
    }

    private WaitlistEntry createEntry(UUID participantId) {
        return WaitlistEntry.join(eventId, participantId, joinedAt);
    }
}
