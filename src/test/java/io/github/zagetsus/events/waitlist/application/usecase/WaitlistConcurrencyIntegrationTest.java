package io.github.zagetsus.events.waitlist.application.usecase;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.infrastructure.integration.participation.WaitlistRegistrationAdapter;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistStatus;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class WaitlistConcurrencyIntegrationTest {

    private enum Outcome {
        SUCCESS,
        DUPLICATE_WAITLIST_ENTRY,
        WITHDRAWAL_NOT_ALLOWED,
        CANCELLATION_NOT_ALLOWED,
        CAPACITY_REACHED,
        WAITLIST_PRIORITY
    }

    @Autowired
    private RegisterParticipantUseCase registerParticipantUseCase;

    @Autowired
    private CancelRegistrationUseCase cancelRegistrationUseCase;

    @Autowired
    private JoinWaitlistUseCase joinWaitlistUseCase;

    @Autowired
    private WithdrawWaitlistUseCase withdrawWaitlistUseCase;

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private WaitlistRepository waitlistRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoSpyBean
    private WaitlistRegistrationAdapter waitlistRegistrationAdapter;

    private final UUID eventId = UUID.randomUUID();

    @AfterEach
    void cleanUp() {
        jdbcClient
                .sql("DELETE FROM outbox_messages WHERE event_id = :eventId")
                .param("eventId", eventId)
                .update();

        jdbcClient
                .sql("DELETE FROM waitlist_entries WHERE event_id = :eventId")
                .param("eventId", eventId)
                .update();

        jdbcClient
                .sql("DELETE FROM registrations WHERE event_id = :eventId")
                .param("eventId", eventId)
                .update();

        jdbcClient
                .sql("DELETE FROM events WHERE id = :eventId")
                .param("eventId", eventId)
                .update();
    }

    @Test
    void shouldPreventConcurrentDuplicateWaitlistEnrollment() throws Exception {

        createEvent(1);
        register(UUID.randomUUID());

        var participantId = UUID.randomUUID();

        var results = executeConcurrently(
                () -> attempt(() -> joinWaitlist(participantId)), () -> attempt(() -> joinWaitlist(participantId)));

        assertTrue(results.contains(Outcome.SUCCESS));
        assertTrue(results.contains(Outcome.DUPLICATE_WAITLIST_ENTRY));

        assertTrue(waitlistRepository.existsWaitingEntry(eventId, participantId));

        var waitingCount = jdbcClient
                .sql("""
                        SELECT COUNT(*)
                        FROM waitlist_entries
                        WHERE event_id = :eventId
                          AND participant_id = :participantId
                          AND status = 'WAITING'
                        """)
                .param("eventId", eventId)
                .param("participantId", participantId)
                .query(Long.class)
                .single();

        assertEquals(1L, waitingCount.longValue());
    }

    @Test
    void shouldPromoteParticipantsAfterConcurrentCancellations() throws Exception {

        createEvent(2);

        var firstOwner = UUID.randomUUID();
        var firstRegistrationId = register(firstOwner);
        var secondOwner = UUID.randomUUID();
        var secondRegistrationId = register(secondOwner);

        var firstParticipant = UUID.randomUUID();
        var secondParticipant = UUID.randomUUID();
        var thirdParticipant = UUID.randomUUID();

        var firstEntryId = joinWaitlist(firstParticipant);
        var secondEntryId = joinWaitlist(secondParticipant);
        var thirdEntryId = joinWaitlist(thirdParticipant);

        var results = executeConcurrently(
                () -> attempt(() -> cancel(firstRegistrationId, firstOwner)),
                () -> attempt(() -> cancel(secondRegistrationId, secondOwner)));

        assertEquals(List.of(Outcome.SUCCESS, Outcome.SUCCESS), results);

        assertEquals(WaitlistStatus.PROMOTED, statusOf(firstEntryId));

        assertEquals(WaitlistStatus.PROMOTED, statusOf(secondEntryId));

        assertEquals(WaitlistStatus.WAITING, statusOf(thirdEntryId));

        assertTrue(isRegistered(firstParticipant));
        assertTrue(isRegistered(secondParticipant));
        assertFalse(isRegistered(thirdParticipant));

        assertEquals(2L, confirmedCount());
    }

    @Test
    void shouldPromoteOnlyOnceWhenSameRegistrationIsCancelledConcurrently() throws Exception {

        createEvent(1);

        var registeredParticipant = UUID.randomUUID();
        var registrationId = register(registeredParticipant);

        var firstParticipant = UUID.randomUUID();
        var secondParticipant = UUID.randomUUID();

        var firstEntryId = joinWaitlist(firstParticipant);
        var secondEntryId = joinWaitlist(secondParticipant);

        var results = executeConcurrently(
                () -> attempt(() -> cancel(registrationId, registeredParticipant)),
                () -> attempt(() -> cancel(registrationId, registeredParticipant)));

        assertTrue(results.contains(Outcome.SUCCESS));
        assertTrue(results.contains(Outcome.CANCELLATION_NOT_ALLOWED));

        assertEquals(WaitlistStatus.PROMOTED, statusOf(firstEntryId));

        assertEquals(WaitlistStatus.WAITING, statusOf(secondEntryId));

        assertTrue(isRegistered(firstParticipant));
        assertFalse(isRegistered(secondParticipant));

        assertEquals(1L, confirmedCount());
    }

    @Test
    void shouldPreserveConsistencyBetweenWithdrawalAndPromotion() throws Exception {

        createEvent(1);

        var registeredParticipant = UUID.randomUUID();
        var registrationId = register(registeredParticipant);

        var waitingParticipant = UUID.randomUUID();
        var entryId = joinWaitlist(waitingParticipant);

        var results = executeConcurrently(
                () -> attempt(() -> cancel(registrationId, registeredParticipant)),
                () -> attempt(() -> withdraw(entryId, waitingParticipant)));

        assertEquals(Outcome.SUCCESS, results.get(0));

        var withdrawalOutcome = results.get(1);

        if (withdrawalOutcome == Outcome.SUCCESS) {
            assertEquals(WaitlistStatus.WITHDRAWN, statusOf(entryId));

            assertFalse(isRegistered(waitingParticipant));
            assertEquals(0L, confirmedCount());

        } else {
            assertEquals(Outcome.WITHDRAWAL_NOT_ALLOWED, withdrawalOutcome);

            assertEquals(WaitlistStatus.PROMOTED, statusOf(entryId));

            assertTrue(isRegistered(waitingParticipant));
            assertEquals(1L, confirmedCount());
        }
    }

    @Test
    void shouldPreventDirectRegistrationFromBypassingConcurrentPromotion() throws Exception {

        createEvent(1);

        var registeredParticipant = UUID.randomUUID();
        var registrationId = register(registeredParticipant);

        var waitingParticipant = UUID.randomUUID();
        var directParticipant = UUID.randomUUID();

        var entryId = joinWaitlist(waitingParticipant);

        var results = executeConcurrently(
                () -> attempt(() -> cancel(registrationId, registeredParticipant)),
                () -> attempt(() -> register(directParticipant)));

        assertEquals(Outcome.SUCCESS, results.get(0));
        assertEquals(Outcome.CAPACITY_REACHED, results.get(1));

        assertEquals(WaitlistStatus.PROMOTED, statusOf(entryId));

        assertTrue(isRegistered(waitingParticipant));
        assertFalse(isRegistered(directParticipant));

        assertEquals(1L, confirmedCount());
    }

    @Test
    void shouldRollbackCancellationWhenPromotionFails() {
        createEvent(1);

        var registeredParticipant = UUID.randomUUID();
        var waitingParticipant = UUID.randomUUID();

        var registrationId = register(registeredParticipant);
        var entryId = joinWaitlist(waitingParticipant);

        doReturn(false).when(waitlistRegistrationAdapter).markPromoted(eventId, entryId);

        assertThrows(IllegalStateException.class, () -> cancel(registrationId, registeredParticipant));

        assertTrue(isRegistered(registeredParticipant));
        assertFalse(isRegistered(waitingParticipant));

        assertEquals(WaitlistStatus.WAITING, statusOf(entryId));

        assertEquals(1L, confirmedCount());
    }

    private void createEvent(int capacity) {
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
                            'Waitlist concurrency test',
                            :capacity,
                            CURRENT_TIMESTAMP + INTERVAL '1 day',
                            'OPEN'
                        )
                        """)
                .param("id", eventId)
                .param("organizerId", UUID.randomUUID())
                .param("capacity", capacity)
                .update();
    }

    private UUID register(UUID participantId) {
        return registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));
    }

    private void cancel(UUID registrationId, UUID actorId) {
        cancelRegistrationUseCase.execute(new CancelRegistrationCommand(eventId, registrationId, actorId));
    }

    private UUID joinWaitlist(UUID participantId) {
        return joinWaitlistUseCase.execute(new JoinWaitlistCommand(eventId, participantId));
    }

    private void withdraw(UUID entryId, UUID actorId) {
        withdrawWaitlistUseCase.execute(new WithdrawWaitlistCommand(eventId, entryId, actorId));
    }

    private WaitlistStatus statusOf(UUID entryId) {
        return waitlistRepository
                .findByIdAndEventId(entryId, eventId)
                .orElseThrow()
                .status();
    }

    private boolean isRegistered(UUID participantId) {
        return registrationRepository.existsConfirmedRegistration(eventId, participantId);
    }

    private long confirmedCount() {
        return registrationRepository.countConfirmedRegistrations(eventId);
    }

    private Outcome attempt(Runnable operation) {
        try {
            operation.run();
            return Outcome.SUCCESS;

        } catch (WaitlistRejectedException exception) {
            return Outcome.valueOf(exception.getReason().name());

        } catch (RegistrationRejectedException exception) {
            return Outcome.valueOf(exception.getReason().name());
        }
    }

    private List<Outcome> executeConcurrently(Callable<Outcome> first, Callable<Outcome> second) throws Exception {

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            try {
                var firstFuture = executor.submit(() -> {
                    ready.countDown();

                    if (!start.await(10, SECONDS)) {
                        throw new IllegalStateException("Concurrent start timeout");
                    }

                    return first.call();
                });

                var secondFuture = executor.submit(() -> {
                    ready.countDown();

                    if (!start.await(10, SECONDS)) {
                        throw new IllegalStateException("Concurrent start timeout");
                    }

                    return second.call();
                });

                assertTrue(ready.await(10, SECONDS));

                start.countDown();

                return List.of(firstFuture.get(20, SECONDS), secondFuture.get(20, SECONDS));

            } finally {
                start.countDown();
                executor.shutdownNow();
            }
        }
    }
}
