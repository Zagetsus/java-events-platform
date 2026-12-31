package io.github.zagetsus.events.messaging;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.exception.EventCancellationRejectedException;
import io.github.zagetsus.events.event.application.port.in.CancelEventCommand;
import io.github.zagetsus.events.event.application.port.in.CancelEventUseCase;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.OutboxRepository;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

// HTTP naming conventions must not change the version 1 payloads.
@SpringBootTest(properties = "spring.jackson.property-naming-strategy=SNAKE_CASE")
@Import(PostgresTestConfiguration.class)
class OutboxWorkflowIntegrationTest {

    @Autowired
    private CreateEventUseCase createEvent;

    @Autowired
    private CancelEventUseCase cancelEvent;

    @Autowired
    private RegisterParticipantUseCase registerParticipant;

    @Autowired
    private CancelRegistrationUseCase cancelRegistration;

    @Autowired
    private JoinWaitlistUseCase joinWaitlist;

    @Autowired
    private WithdrawWaitlistUseCase withdrawWaitlist;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private Clock clock;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private OutboxRepository outboxRepository;

    private final UUID organizerId = UUID.randomUUID();
    private final UUID participantId = UUID.randomUUID();
    private final UUID waitingParticipantId = UUID.randomUUID();
    private UUID eventId;
    private Instant startsAt;

    @BeforeEach
    void setUp() {
        startsAt = clock.instant()
                .plus(1, ChronoUnit.DAYS)
                .truncatedTo(ChronoUnit.SECONDS)
                .plusNanos(123456789);
        eventId = createEvent.execute(new CreateEventCommand(organizerId, "  Outbox \"workflow\" 🐺  ", startsAt, 1));
    }

    @AfterEach
    void cleanUp() {
        if (eventId == null) {
            return;
        }
        jdbcClient
                .sql("DELETE FROM outbox_messages WHERE event_id = ?")
                .param(eventId)
                .update();
        jdbcClient
                .sql("DELETE FROM waitlist_entries WHERE event_id = ?")
                .param(eventId)
                .update();
        jdbcClient
                .sql("DELETE FROM registrations WHERE event_id = ?")
                .param(eventId)
                .update();
        jdbcClient.sql("DELETE FROM events WHERE id = ?").param(eventId).update();
    }

    @Test
    void shouldPersistTheSameMicrosecondStartInEventAndPayload() {
        var persisted = jdbcClient
                .sql("SELECT starts_at FROM events WHERE id = ?")
                .param(eventId)
                .query(OffsetDateTime.class)
                .single()
                .toInstant();
        var created = assertMessages("event.created").getFirst();

        assertEquals(startsAt.minusNanos(789), persisted);
        assertEquals(persisted.toString(), created.payload().get("startsAt"));
    }

    @ParameterizedTest
    @CsvSource({"DEFAULT,false", "REPEATABLE_READ,false", "SERIALIZABLE,false", "READ_COMMITTED,true"})
    void shouldRejectIncompatibleOuterTransaction(Isolation isolation, boolean readOnly) {
        var before = messages();
        var outer = new TransactionTemplate(transactionManager);
        outer.setIsolationLevel(isolation.value());
        outer.setReadOnly(readOnly);

        outer.executeWithoutResult(_ -> assertThrows(IllegalTransactionStateException.class, this::register));

        assertEquals(0, registrationCount());
        assertEquals(before, messages());
    }

    @Test
    void shouldJoinWritableReadCommittedTransactionForBusinessAndOutboxWrites() {
        var outer = new TransactionTemplate(transactionManager);
        outer.setIsolationLevel(Isolation.READ_COMMITTED.value());
        var before = messages();

        outer.executeWithoutResult(status -> {
            var registrationId = register();
            assertEquals(registrationId, confirmedRegistration(participantId));
            assertMessages("event.created", "registration.confirmed");
            status.setRollbackOnly();
        });

        assertEquals(0, registrationCount());
        assertEquals(before, messages());

        var committed = outer.execute(_ -> register());
        assertEquals(committed, confirmedRegistration(participantId));
        assertMessages("event.created", "registration.confirmed");
    }

    @Test
    void shouldRecordCreationAndDirectRegistrationLifecycle() {
        var created = assertMessages("event.created").getFirst();
        var eventPayload = Map.of(
                "organizerId",
                organizerId.toString(),
                "title",
                "Outbox \"workflow\" 🐺",
                "startsAt",
                startsAt.truncatedTo(ChronoUnit.MICROS).toString(),
                "capacity",
                1);
        assertEquals(eventPayload, created.payload());

        var registrationId = register();
        var payload = Map.of("registrationId", registrationId.toString(), "participantId", participantId.toString());
        var confirmed =
                assertMessages("event.created", "registration.confirmed").getLast();
        assertEquals(payload, confirmed.payload());

        cancel(registrationId);
        var cancelled = assertMessages("event.created", "registration.confirmed", "registration.cancelled")
                .getLast();
        assertEquals(payload, cancelled.payload());
    }

    @Test
    void shouldRecordWaitlistEnrollmentAndWithdrawal() {
        register();
        var entryId = join();
        var payload = Map.of("waitlistEntryId", entryId.toString(), "participantId", waitingParticipantId.toString());
        var joined = assertMessages("event.created", "registration.confirmed", "waitlist.joined")
                .getLast();
        assertEquals(payload, joined.payload());

        withdrawWaitlist.execute(new WithdrawWaitlistCommand(eventId, entryId, waitingParticipantId));
        var withdrawn = assertMessages(
                        "event.created", "registration.confirmed", "waitlist.joined", "waitlist.withdrawn")
                .getLast();
        assertEquals(payload, withdrawn.payload());
    }

    @Test
    void shouldRecordCancellationThenPromotionWithoutAnotherConfirmation() {
        var registrationId = register();
        var entryId = join();

        cancel(registrationId);

        var messages = assertMessages(
                "event.created",
                "registration.confirmed",
                "waitlist.joined",
                "registration.cancelled",
                "waitlist.promoted");
        var cancelled = messages.get(3);
        var promoted = messages.getLast();
        assertEquals(
                Map.of("registrationId", registrationId.toString(), "participantId", participantId.toString()),
                cancelled.payload());
        assertEquals(cancelled.occurredAt(), promoted.occurredAt());
        assertEquals(
                Map.of(
                        "registrationId",
                                confirmedRegistration(waitingParticipantId).toString(),
                        "participantId", waitingParticipantId.toString(),
                        "waitlistEntryId", entryId.toString()),
                promoted.payload());
        assertEquals("PROMOTED", waitlistStatus(entryId));
    }

    @Test
    void shouldRecordOnlyEventCancellationForBulkInvalidation() {
        var registrationId = register();
        var entryId = join();

        cancelEvent.execute(new CancelEventCommand(eventId, organizerId));

        assertEquals("CANCELLED", registrationStatus(registrationId));
        assertEquals("INVALIDATED", waitlistStatus(entryId));
        var cancelled = assertMessages("event.created", "registration.confirmed", "waitlist.joined", "event.cancelled")
                .getLast();
        assertEquals(Map.of("organizerId", organizerId.toString()), cancelled.payload());
    }

    @Test
    void shouldRejectBothEnrollmentPathsAfterStartWithoutRecordingMessages() {
        register();
        var before = messages();
        jdbcClient
                .sql("UPDATE events SET starts_at = CURRENT_TIMESTAMP - INTERVAL '1 day' WHERE id = ?")
                .param(eventId)
                .update();

        var registration = assertThrows(
                RegistrationRejectedException.class,
                () -> registerParticipant.execute(new RegisterParticipantCommand(eventId, waitingParticipantId)));
        var enrollment = assertThrows(WaitlistRejectedException.class, this::join);

        assertEquals(RegistrationRejectedException.Reason.EVENT_ALREADY_STARTED, registration.getReason());
        assertEquals(WaitlistRejectedException.Reason.EVENT_ALREADY_STARTED, enrollment.getReason());
        assertEquals(before, messages());
    }

    @Test
    void shouldLeaveOutboxUnchangedOnBusinessRejections() {
        var registrationId = register();
        var before = messages();
        assertThrows(RegistrationRejectedException.class, this::register);
        assertThrows(
                RegistrationRejectedException.class,
                () -> registerParticipant.execute(new RegisterParticipantCommand(eventId, waitingParticipantId)));
        assertThrows(
                WaitlistRejectedException.class,
                () -> joinWaitlist.execute(new JoinWaitlistCommand(eventId, participantId)));
        assertEquals(before, messages());

        var entryId = join();
        cancelEvent.execute(new CancelEventCommand(eventId, organizerId));
        var afterCancellation = messages();
        assertThrows(RegistrationRejectedException.class, () -> cancel(registrationId));
        assertThrows(
                WaitlistRejectedException.class,
                () -> withdrawWaitlist.execute(new WithdrawWaitlistCommand(eventId, entryId, waitingParticipantId)));
        assertThrows(
                EventCancellationRejectedException.class,
                () -> cancelEvent.execute(new CancelEventCommand(eventId, organizerId)));
        assertEquals(afterCancellation, messages());
    }

    @Test
    void shouldRollBackRegistrationWhenConfirmationAppendFails() {
        var before = messages();
        failAppend("registration.confirmed", () -> assertNotNull(confirmedRegistration(participantId)));

        assertThrows(DuplicateKeyException.class, this::register);

        assertEquals(0, registrationCount());
        assertEquals(before, messages());
    }

    @Test
    void shouldRollBackCancellationAndPromotionWhenPromotionAppendFails() {
        var registrationId = register();
        var entryId = join();
        var before = assertMessages("event.created", "registration.confirmed", "waitlist.joined");
        failAppend("waitlist.promoted", () -> {
            var cancellation = assertMessages(
                            "event.created", "registration.confirmed", "waitlist.joined", "registration.cancelled")
                    .getLast();
            assertEquals(registrationId.toString(), cancellation.payload().get("registrationId"));
            assertEquals("CANCELLED", registrationStatus(registrationId));
            assertNotNull(confirmedRegistration(waitingParticipantId));
            assertEquals("PROMOTED", waitlistStatus(entryId));
        });

        assertThrows(DuplicateKeyException.class, () -> cancel(registrationId));

        assertEquals(1, registrationCount());
        assertEquals(registrationId, confirmedRegistration(participantId));
        assertEquals("WAITING", waitlistStatus(entryId));
        assertEquals(before, messages());
    }

    @Test
    void shouldRollBackEventCancellationAndInvalidationWhenAppendFails() {
        var registrationId = register();
        var entryId = join();
        var before = messages();
        failAppend("event.cancelled", () -> {
            assertEquals("CANCELLED", eventStatus());
            assertEquals("CANCELLED", registrationStatus(registrationId));
            assertEquals("INVALIDATED", waitlistStatus(entryId));
        });

        assertThrows(
                DuplicateKeyException.class, () -> cancelEvent.execute(new CancelEventCommand(eventId, organizerId)));

        assertEquals("OPEN", eventStatus());
        assertEquals("CONFIRMED", registrationStatus(registrationId));
        assertEquals("WAITING", waitlistStatus(entryId));
        assertEquals(before, messages());
    }

    @Test
    void shouldRecordExactlyOneCancellationForConcurrentDuplicateRequests() throws Exception {
        var registrationId = register();
        var start = new CyclicBarrier(2);
        Callable<Boolean> attempt = () -> {
            start.await(10, SECONDS);
            try {
                cancel(registrationId);
                return true;
            } catch (RegistrationRejectedException exception) {
                assertEquals(RegistrationRejectedException.Reason.CANCELLATION_NOT_ALLOWED, exception.getReason());
                return false;
            }
        };

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(attempt);
            var second = executor.submit(attempt);
            assertNotEquals(first.get(20, SECONDS), second.get(20, SECONDS));
        }

        assertEquals("CANCELLED", registrationStatus(registrationId));
        var cancelled = assertMessages("event.created", "registration.confirmed", "registration.cancelled")
                .getLast();
        assertEquals(
                Map.of("registrationId", registrationId.toString(), "participantId", participantId.toString()),
                cancelled.payload());
    }

    private void failAppend(String type, Runnable verifyInFlightState) {
        var target = AopTestUtils.<OutboxRepository>getUltimateTargetObject(outboxRepository);
        var failure = doAnswer(invocation -> {
            IntegrationEvent message = invocation.getArgument(0);
            verifyInFlightState.run();
            // Reserve this message ID in the current transaction so PostgreSQL rejects the real append.
            jdbcClient.sql("""
                        INSERT INTO outbox_messages (id, event_id, event_type, event_version, occurred_at, payload)
                        VALUES (?, ?, 'test.collision', 1, CURRENT_TIMESTAMP, '{}')
                        """).param(message.id()).param(eventId).update();
            return invocation.callRealMethod();
        });
        failure.when(target).append(argThat(row -> eventId.equals(row.eventId()) && type.equals(row.type())));
    }

    private UUID register() {
        return registerParticipant.execute(new RegisterParticipantCommand(eventId, participantId));
    }

    private UUID join() {
        return joinWaitlist.execute(new JoinWaitlistCommand(eventId, waitingParticipantId));
    }

    private void cancel(UUID registrationId) {
        cancelRegistration.execute(new CancelRegistrationCommand(eventId, registrationId, participantId));
    }

    private UUID confirmedRegistration(UUID participant) {
        return jdbcClient
                .sql("""
                SELECT id FROM registrations
                WHERE event_id = ? AND participant_id = ? AND status = 'CONFIRMED'
                """)
                .param(eventId)
                .param(participant)
                .query(UUID.class)
                .single();
    }

    private int registrationCount() {
        return jdbcClient
                .sql("SELECT count(*) FROM registrations WHERE event_id = ?")
                .param(eventId)
                .query(Integer.class)
                .single();
    }

    private String registrationStatus(UUID id) {
        return jdbcClient
                .sql("SELECT status FROM registrations WHERE id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    private String waitlistStatus(UUID id) {
        return jdbcClient
                .sql("SELECT status FROM waitlist_entries WHERE id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    private String eventStatus() {
        return jdbcClient
                .sql("SELECT status FROM events WHERE id = ?")
                .param(eventId)
                .query(String.class)
                .single();
    }

    private List<Message> assertMessages(String... types) {
        var rows = messages();
        assertEquals(List.of(types), rows.stream().map(Message::type).toList());
        assertEquals(rows.size(), rows.stream().map(Message::id).distinct().count());
        return rows;
    }

    private List<Message> messages() {
        return jdbcClient
                .sql("""
                SELECT id, event_id, event_type, event_version, occurred_at, payload, published_at
                FROM outbox_messages WHERE event_id = ? ORDER BY outbox_sequence
                """)
                .param(eventId)
                .query((rs, _) -> {
                    var id = rs.getObject("id", UUID.class);
                    assertNotNull(id);
                    assertNotEquals(eventId, id);
                    assertEquals(eventId, rs.getObject("event_id", UUID.class));
                    assertEquals(1, rs.getInt("event_version"));
                    assertNull(rs.getObject("published_at"));
                    return new Message(
                            id,
                            rs.getString("event_type"),
                            rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                            jsonMapper.readValue(rs.getString("payload"), new TypeReference<>() {}));
                })
                .list();
    }

    private record Message(UUID id, String type, Instant occurredAt, Map<String, Object> payload) {}
}
