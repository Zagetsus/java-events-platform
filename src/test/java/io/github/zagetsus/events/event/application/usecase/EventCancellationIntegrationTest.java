package io.github.zagetsus.events.event.application.usecase;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.in.CancelEventCommand;
import io.github.zagetsus.events.event.application.port.in.CancelEventUseCase;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.model.RegistrationStatus;
import io.github.zagetsus.events.waitlist.application.exception.WaitlistRejectedException;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistInvalidationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistStatus;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class EventCancellationIntegrationTest {

    @Autowired
    private CreateEventUseCase createEventUseCase;

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private WaitlistRepository waitlistRepository;

    @Autowired
    private RegisterParticipantUseCase registerParticipantUseCase;

    @Autowired
    private JoinWaitlistUseCase joinWaitlistUseCase;

    @Autowired
    private WithdrawWaitlistUseCase withdrawWaitlistUseCase;

    @Autowired
    private CancelEventUseCase cancelEventUseCase;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private Clock clock;

    @MockitoSpyBean
    private WaitlistInvalidationRepository waitlistInvalidationRepository;

    private final UUID organizerId = UUID.randomUUID();
    private UUID eventId;

    @BeforeEach
    void setUp() {
        var now = clock.instant();

        eventId = createEventUseCase.execute(
                new CreateEventCommand(organizerId, "Event cancellation test", now.plus(Duration.ofDays(1)), 1));
    }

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
    void shouldCancelEventWithoutPromotingWaitingParticipants() {
        var registeredParticipant = UUID.randomUUID();
        var waitingParticipant = UUID.randomUUID();

        var registrationId = register(registeredParticipant);

        var waitingEntryId = joinWaitlist(waitingParticipant);
        var withdrawingParticipant = UUID.randomUUID();
        var withdrawnEntryId = joinWaitlist(withdrawingParticipant);

        withdrawWaitlistUseCase.execute(new WithdrawWaitlistCommand(eventId, withdrawnEntryId, withdrawingParticipant));

        cancelEvent();

        assertEquals("CANCELLED", eventStatus());

        var registration = registrationRepository
                .findByIdAndEventId(registrationId, eventId)
                .orElseThrow();

        assertEquals(RegistrationStatus.CANCELLED, registration.getStatus());

        assertEquals(WaitlistStatus.INVALIDATED, waitlistStatus(waitingEntryId));

        assertEquals(WaitlistStatus.WITHDRAWN, waitlistStatus(withdrawnEntryId));

        assertFalse(registrationRepository.existsConfirmedRegistration(eventId, waitingParticipant));

        assertEquals(0L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldRollbackEventCancellationWhenInvalidationFails() {
        var registeredParticipant = UUID.randomUUID();
        var waitingParticipant = UUID.randomUUID();

        register(registeredParticipant);

        var entryId = joinWaitlist(waitingParticipant);
        var target =
                AopTestUtils.<WaitlistInvalidationRepository>getUltimateTargetObject(waitlistInvalidationRepository);

        doThrow(new IllegalStateException("Simulated waitlist invalidation failure"))
                .when(target)
                .invalidateWaitingEntries(eventId);

        assertThrows(IllegalStateException.class, this::cancelEvent);

        assertEquals("OPEN", eventStatus());

        assertTrue(registrationRepository.existsConfirmedRegistration(eventId, registeredParticipant));

        assertEquals(WaitlistStatus.WAITING, waitlistStatus(entryId));

        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldRejectNewParticipationAfterEventCancellation() {
        cancelEvent();

        var registrationException =
                assertThrows(RegistrationRejectedException.class, () -> register(UUID.randomUUID()));

        assertEquals(RegistrationRejectedException.Reason.EVENT_NOT_OPEN, registrationException.getReason());

        var waitlistException = assertThrows(WaitlistRejectedException.class, () -> joinWaitlist(UUID.randomUUID()));

        assertEquals(WaitlistRejectedException.Reason.EVENT_NOT_OPEN, waitlistException.getReason());
    }

    @Test
    void shouldPreventConcurrentEnrollmentFromSurvivingEventCancellation() throws Exception {

        register(UUID.randomUUID());

        var participantId = UUID.randomUUID();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            try {
                var cancellation = executor.submit(() -> {
                    awaitStart(ready, start);

                    cancelEvent();

                    return null;
                });

                var enrollment = executor.submit(() -> {
                    awaitStart(ready, start);

                    try {
                        return Optional.of(joinWaitlist(participantId));

                    } catch (WaitlistRejectedException exception) {
                        assertEquals(WaitlistRejectedException.Reason.EVENT_NOT_OPEN, exception.getReason());

                        return Optional.<UUID>empty();
                    }
                });

                assertTrue(ready.await(10, SECONDS));

                start.countDown();

                cancellation.get(20, SECONDS);

                var entryId = enrollment.get(20, SECONDS);

                entryId.ifPresent(id -> assertEquals(WaitlistStatus.INVALIDATED, waitlistStatus(id)));

                assertEquals("CANCELLED", eventStatus());

                assertFalse(waitlistRepository.existsWaitingEntry(eventId, participantId));

                assertEquals(0L, registrationRepository.countConfirmedRegistrations(eventId));

            } finally {
                start.countDown();
                executor.shutdownNow();
            }
        }
    }

    private void awaitStart(CountDownLatch ready, CountDownLatch start) throws InterruptedException {

        ready.countDown();

        if (!start.await(10, SECONDS)) {
            throw new IllegalStateException("Concurrent start timeout");
        }
    }

    private UUID register(UUID participantId) {
        return registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));
    }

    private UUID joinWaitlist(UUID participantId) {
        return joinWaitlistUseCase.execute(new JoinWaitlistCommand(eventId, participantId));
    }

    private void cancelEvent() {
        cancelEventUseCase.execute(new CancelEventCommand(eventId, organizerId));
    }

    private String eventStatus() {
        return jdbcClient
                .sql("SELECT status FROM events WHERE id = :eventId")
                .param("eventId", eventId)
                .query(String.class)
                .single();
    }

    private WaitlistStatus waitlistStatus(UUID entryId) {
        return waitlistRepository
                .findByIdAndEventId(entryId, eventId)
                .orElseThrow()
                .status();
    }
}
