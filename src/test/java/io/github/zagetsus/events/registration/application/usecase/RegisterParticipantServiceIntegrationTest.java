package io.github.zagetsus.events.registration.application.usecase;

import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException.Reason;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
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
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class RegisterParticipantServiceIntegrationTest {

    @Autowired
    private RegisterParticipantUseCase registerParticipantUseCase;

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private JdbcClient jdbcClient;

    private final List<UUID> eventIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (var eventId : eventIds) {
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

        var results = executeConcurrently(commands);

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

        var results = executeConcurrently(commands);

        assertEquals(1L, results.stream().filter(Optional::isEmpty).count());

        assertEquals(
                7L,
                results.stream()
                        .flatMap(Optional::stream)
                        .filter(reason -> reason == Reason.DUPLICATE_REGISTRATION)
                        .count());

        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));
    }

    private UUID persistEvent(int capacity) {
        var now = Instant.now();

        var event = Event.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Concurrency Test Event",
                now.plus(1, ChronoUnit.DAYS),
                capacity,
                now);

        eventRepository.save(event);
        eventIds.add(event.getId());

        return event.getId();
    }

    private List<Optional<Reason>> executeConcurrently(List<RegisterParticipantCommand> commands)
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

                        return attemptRegistration(command);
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

    private Optional<Reason> attemptRegistration(RegisterParticipantCommand command) {
        try {
            registerParticipantUseCase.execute(command);

            return Optional.empty();
        } catch (RegistrationRejectedException exception) {
            return Optional.of(exception.getReason());
        }
    }
}
