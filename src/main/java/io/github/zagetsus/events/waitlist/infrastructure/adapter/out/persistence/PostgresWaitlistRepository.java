package io.github.zagetsus.events.waitlist.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.waitlist.application.port.out.WaitlistInvalidationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PostgresWaitlistRepository implements WaitlistRepository, WaitlistInvalidationRepository {

    private final JdbcClient jdbcClient;

    public PostgresWaitlistRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(WaitlistEntry entry) {
        jdbcClient
                .sql("""
                        INSERT INTO waitlist_entries (
                            id,
                            event_id,
                            participant_id,
                            joined_at,
                            status
                        )
                        VALUES (
                            :id,
                            :eventId,
                            :participantId,
                            :joinedAt,
                            :status
                        )
                        """)
                .param("id", entry.id())
                .param("eventId", entry.eventId())
                .param("participantId", entry.participantId())
                .param("joinedAt", entry.joinedAt().atOffset(ZoneOffset.UTC))
                .param("status", entry.status().name())
                .update();
    }

    @Override
    public Optional<WaitlistEntry> findByIdAndEventId(UUID id, UUID eventId) {

        return jdbcClient
                .sql("""
                        SELECT id,
                               event_id,
                               participant_id,
                               joined_at,
                               status
                        FROM waitlist_entries
                        WHERE id = :id
                          AND event_id = :eventId
                        """)
                .param("id", id)
                .param("eventId", eventId)
                .query(PostgresWaitlistRepository::mapRow)
                .optional();
    }

    @Override
    public boolean existsWaitingEntry(UUID eventId, UUID participantId) {

        return jdbcClient
                .sql("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM waitlist_entries
                            WHERE event_id = :eventId
                              AND participant_id = :participantId
                              AND status = 'WAITING'
                        )
                        """)
                .param("eventId", eventId)
                .param("participantId", participantId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public Optional<WaitlistEntry> findOldestWaitingEntry(UUID eventId) {

        return jdbcClient
                .sql("""
                        SELECT id,
                               event_id,
                               participant_id,
                               joined_at,
                               status
                        FROM waitlist_entries
                        WHERE event_id = :eventId
                          AND status = 'WAITING'
                        ORDER BY queue_sequence ASC
                        LIMIT 1
                        """)
                .param("eventId", eventId)
                .query(PostgresWaitlistRepository::mapRow)
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean updateStatus(WaitlistEntry entry) {
        return jdbcClient
                        .sql("""
                                UPDATE waitlist_entries
                                SET status = :status
                                WHERE id = :id
                                  AND event_id = :eventId
                                  AND status = 'WAITING'
                                  AND :status <> 'WAITING'
                                """)
                        .param("id", entry.id())
                        .param("eventId", entry.eventId())
                        .param("status", entry.status().name())
                        .update()
                == 1;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateWaitingEntries(UUID eventId) {
        jdbcClient.sql("""
                    UPDATE waitlist_entries
                    SET status = 'INVALIDATED'
                    WHERE event_id = :eventId
                      AND status = 'WAITING'
                    """).param("eventId", eventId).update();
    }

    private static WaitlistEntry mapRow(ResultSet resultSet, int rowNum) throws SQLException {

        return WaitlistEntry.rehydrate(
                resultSet.getObject("id", UUID.class),
                resultSet.getObject("event_id", UUID.class),
                resultSet.getObject("participant_id", UUID.class),
                resultSet.getObject("joined_at", OffsetDateTime.class).toInstant(),
                WaitlistStatus.valueOf(resultSet.getString("status")));
    }
}
