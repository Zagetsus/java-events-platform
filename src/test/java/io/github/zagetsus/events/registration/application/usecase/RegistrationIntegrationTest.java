package io.github.zagetsus.events.registration.application.usecase;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.model.RegistrationStatus;
import io.github.zagetsus.events.registration.infrastructure.observability.RegistrationObservability;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class RegistrationIntegrationTest {

    @Autowired
    private RegisterParticipantUseCase registerParticipantUseCase;

    @Autowired
    private CancelRegistrationUseCase cancelRegistrationUseCase;

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private CreateEventUseCase createEventUseCase;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private JdbcClient jdbcClient;

    private final List<UUID> eventIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (var eventId : eventIds) {
            jdbcClient
                    .sql("DELETE FROM outbox_messages WHERE event_id = :eventId")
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
    }

    @Test
    void shouldRegisterParticipant() {
        var eventId = persistEvent(10);
        var participantId = UUID.randomUUID();

        var registrationId = registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));

        assertNotNull(registrationId);
        assertTrue(registrationRepository.existsConfirmedRegistration(eventId, participantId));
        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldPreventOverbookingUnderConcurrentRequests()
            throws InterruptedException, ExecutionException, TimeoutException {

        var eventId = persistEvent(3);

        var commands = IntStream.range(0, 8)
                .mapToObj(_ -> new RegisterParticipantCommand(eventId, UUID.randomUUID()))
                .toList();

        var results = executeConcurrently(commands, registerParticipantUseCase::execute);

        assertEquals(3L, results.stream().filter(Optional::isEmpty).count());

        assertEquals(
                5L,
                results.stream()
                        .flatMap(Optional::stream)
                        .filter(reason -> reason == Reason.CAPACITY_REACHED)
                        .count());

        assertEquals(3L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldPreventDuplicateRegistrationsUnderConcurrentRequests()
            throws InterruptedException, ExecutionException, TimeoutException {

        var eventId = persistEvent(10);
        var participantId = UUID.randomUUID();

        var commands = Collections.nCopies(8, new RegisterParticipantCommand(eventId, participantId));

        var results = executeConcurrently(commands, registerParticipantUseCase::execute);

        assertEquals(1L, results.stream().filter(Optional::isEmpty).count());

        assertEquals(
                7L,
                results.stream()
                        .flatMap(Optional::stream)
                        .filter(reason -> reason == Reason.DUPLICATE_REGISTRATION)
                        .count());

        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldReleaseCapacityAndPreserveRegistrationHistory() {
        var eventId = persistEvent(1);
        var participantId = UUID.randomUUID();

        var registrationId = registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));

        cancelRegistrationUseCase.execute(new CancelRegistrationCommand(eventId, registrationId, participantId));

        assertEquals(0L, registrationRepository.countConfirmedRegistrations(eventId));

        var cancelled = registrationRepository
                .findByIdAndEventId(registrationId, eventId)
                .orElseThrow();

        assertEquals(RegistrationStatus.CANCELLED, cancelled.getStatus());

        var newRegistrationId =
                registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));

        assertNotEquals(registrationId, newRegistrationId);
        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldRejectCancellationOfRegistrationBelongingToAnotherEvent() {
        var eventId = persistEvent(1);
        var anotherEventId = persistEvent(1);

        var participantId = UUID.randomUUID();
        var registrationId = registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));

        var exception = assertThrows(
                RegistrationRejectedException.class,
                () -> cancelRegistrationUseCase.execute(
                        new CancelRegistrationCommand(anotherEventId, registrationId, participantId)));

        assertEquals(Reason.REGISTRATION_NOT_FOUND, exception.getReason());
        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldPreventConcurrentCancellationOfSameRegistration()
            throws InterruptedException, ExecutionException, TimeoutException {

        var eventId = persistEvent(1);

        var participantId = UUID.randomUUID();
        var registrationId = registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, participantId));

        var commands = Collections.nCopies(2, new CancelRegistrationCommand(eventId, registrationId, participantId));

        var results = executeConcurrently(commands, cancelRegistrationUseCase::execute);

        assertEquals(1L, results.stream().filter(Optional::isEmpty).count());

        assertEquals(
                1L,
                results.stream()
                        .flatMap(Optional::stream)
                        .filter(reason -> reason == Reason.CANCELLATION_NOT_ALLOWED)
                        .count());

        assertEquals(0L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    @Test
    void shouldRecordRegistrationAndCancellationMetrics() {
        var eventId = persistEvent(1);
        var participantId = UUID.randomUUID();

        var registrationMetric = RegistrationObservability.OPERATION_METRIC;
        var lockMetric = RegistrationObservability.EVENT_LOCK_METRIC;

        var confirmedBefore =
                metricCount(registrationMetric, "operation", "register", "outcome", "success", "reason", "none");

        var rejectedBefore = metricCount(
                registrationMetric, "operation", "register", "outcome", "rejected", "reason", "duplicate_registration");

        var cancelledBefore =
                metricCount(registrationMetric, "operation", "cancel", "outcome", "success", "reason", "none");

        var locksBefore = metricCount(lockMetric, "outcome", "acquired");

        var command = new RegisterParticipantCommand(eventId, participantId);

        var registrationId = registerParticipantUseCase.execute(command);

        assertThrows(RegistrationRejectedException.class, () -> registerParticipantUseCase.execute(command));

        cancelRegistrationUseCase.execute(new CancelRegistrationCommand(eventId, registrationId, participantId));

        assertEquals(
                confirmedBefore + 1,
                metricCount(registrationMetric, "operation", "register", "outcome", "success", "reason", "none"));

        assertEquals(
                rejectedBefore + 1,
                metricCount(
                        registrationMetric,
                        "operation",
                        "register",
                        "outcome",
                        "rejected",
                        "reason",
                        "duplicate_registration"));

        assertEquals(
                cancelledBefore + 1,
                metricCount(registrationMetric, "operation", "cancel", "outcome", "success", "reason", "none"));

        assertEquals(locksBefore + 3, metricCount(lockMetric, "outcome", "acquired"));
    }

    private UUID persistEvent(int capacity) {
        var now = Instant.now();

        var eventId = createEventUseCase.execute(new CreateEventCommand(
                UUID.randomUUID(), "Concurrency Test Event", now.plus(1, ChronoUnit.DAYS), capacity));
        eventIds.add(eventId);
        return eventId;
    }

    private <T> List<Optional<Reason>> executeConcurrently(List<T> commands, Consumer<T> operation)
            throws InterruptedException, ExecutionException, TimeoutException {

        var ready = new CountDownLatch(commands.size());
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(commands.size())) {
            try {
                var futures = new ArrayList<Future<Optional<Reason>>>();

                for (var command : commands) {
                    futures.add(executor.submit(() -> {
                        ready.countDown();

                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Concurrency test start timed out");
                        }

                        return attemptOperation(() -> operation.accept(command));
                    }));
                }

                assertTrue(ready.await(10, TimeUnit.SECONDS));

                start.countDown();

                var results = new ArrayList<Optional<Reason>>();

                for (var future : futures) {
                    results.add(future.get(20, TimeUnit.SECONDS));
                }

                return results;
            } finally {
                start.countDown();
                executor.shutdownNow();
            }
        }
    }

    private Optional<Reason> attemptOperation(Runnable operation) {
        try {
            operation.run();

            return Optional.empty();
        } catch (RegistrationRejectedException exception) {
            return Optional.of(exception.getReason());
        }
    }

    private long metricCount(String metric, String... tags) {
        var timer = meterRegistry.find(metric).tags(tags).timer();

        return timer == null ? 0L : timer.count();
    }
}
