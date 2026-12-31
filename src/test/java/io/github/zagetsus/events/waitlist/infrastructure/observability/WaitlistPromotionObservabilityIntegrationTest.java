package io.github.zagetsus.events.waitlist.infrastructure.observability;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class WaitlistPromotionObservabilityIntegrationTest {

    @Autowired
    private CreateEventUseCase createEventUseCase;

    @Autowired
    private RegisterParticipantUseCase registerParticipantUseCase;

    @Autowired
    private CancelRegistrationUseCase cancelRegistrationUseCase;

    @Autowired
    private JoinWaitlistUseCase joinWaitlistUseCase;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private Clock clock;

    private final UUID registeredParticipant = UUID.randomUUID();
    private UUID eventId;

    @BeforeEach
    void setUp() {

        eventId = createEventUseCase.execute(new CreateEventCommand(
                UUID.randomUUID(),
                "Waitlist observability test",
                clock.instant().plus(Duration.ofDays(1)),
                1));
    }

    @AfterEach
    void cleanUp() {

        if (eventId == null) {
            return;
        }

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
    void shouldRecordPromotionOnlyAfterTransactionCommits() {

        var registrationId = registerParticipant();
        var waitlistEntryId = joinWaitlist();

        var initialCount = promotionCount();

        var transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        transactionTemplate.executeWithoutResult(_ -> {
            cancelRegistrationUseCase.execute(
                    new CancelRegistrationCommand(eventId, registrationId, registeredParticipant));

            assertEquals("PROMOTED", waitlistStatus(waitlistEntryId));

            assertEquals(initialCount, promotionCount());
        });

        assertEquals("PROMOTED", waitlistStatus(waitlistEntryId));
        assertEquals(initialCount + 1.0, promotionCount());
    }

    @Test
    void shouldNotRecordPromotionWhenTransactionRollsBack() {

        var registrationId = registerParticipant();
        var waitlistEntryId = joinWaitlist();

        var initialCount = promotionCount();

        var transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        transactionTemplate.executeWithoutResult(status -> {
            cancelRegistrationUseCase.execute(
                    new CancelRegistrationCommand(eventId, registrationId, registeredParticipant));

            assertEquals("PROMOTED", waitlistStatus(waitlistEntryId));
            assertEquals(initialCount, promotionCount());

            status.setRollbackOnly();
        });

        assertEquals("WAITING", waitlistStatus(waitlistEntryId));
        assertEquals("CONFIRMED", registrationStatus(registrationId));
        assertEquals(initialCount, promotionCount());
    }

    @Test
    void shouldNotRecordPromotionWhenWaitlistIsEmpty() {

        var registrationId = registerParticipant();

        var initialCount = promotionCount();

        cancelRegistrationUseCase.execute(
                new CancelRegistrationCommand(eventId, registrationId, registeredParticipant));

        assertEquals(initialCount, promotionCount());

        assertEquals("CANCELLED", registrationStatus(registrationId));
    }

    private UUID registerParticipant() {

        return registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, registeredParticipant));
    }

    private UUID joinWaitlist() {

        return joinWaitlistUseCase.execute(new JoinWaitlistCommand(eventId, UUID.randomUUID()));
    }

    private double promotionCount() {

        return meterRegistry
                .get(WaitlistObservability.PROMOTION_METRIC)
                .counter()
                .count();
    }

    private String waitlistStatus(UUID entryId) {

        return jdbcClient.sql("""
                        SELECT status
                        FROM waitlist_entries
                        WHERE id = :id
                        """).param("id", entryId).query(String.class).single();
    }

    private String registrationStatus(UUID registrationId) {

        return jdbcClient
                .sql("""
                        SELECT status
                        FROM registrations
                        WHERE id = :id
                        """)
                .param("id", registrationId)
                .query(String.class)
                .single();
    }
}
