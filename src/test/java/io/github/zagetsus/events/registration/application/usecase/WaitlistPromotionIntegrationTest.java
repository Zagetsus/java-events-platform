package io.github.zagetsus.events.registration.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.registration.application.exception.RegistrationRejectedException;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationCommand;
import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistCommand;
import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistStatus;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional(isolation = Isolation.READ_COMMITTED)
class WaitlistPromotionIntegrationTest {

    @Autowired
    private RegisterParticipantUseCase registerParticipantUseCase;

    @Autowired
    private CancelRegistrationUseCase cancelRegistrationUseCase;

    @Autowired
    private JoinWaitlistUseCase joinWaitlistUseCase;

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private WaitlistRepository waitlistRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private Clock clock;

    private final UUID eventId = UUID.randomUUID();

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
                            'Waitlist promotion test',
                            1,
                            CURRENT_TIMESTAMP + INTERVAL '1 day',
                            'OPEN'
                        )
                        """)
                .param("id", eventId)
                .param("organizerId", UUID.randomUUID())
                .update();
    }

    @Test
    void shouldPromoteOldestWaitingParticipantAfterCancellation() {
        var registeredParticipant = UUID.randomUUID();
        var firstWaitingParticipant = UUID.randomUUID();
        var secondWaitingParticipant = UUID.randomUUID();

        var registrationId =
                registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, registeredParticipant));

        var firstEntryId = joinWaitlistUseCase.execute(new JoinWaitlistCommand(eventId, firstWaitingParticipant));

        var secondEntryId = joinWaitlistUseCase.execute(new JoinWaitlistCommand(eventId, secondWaitingParticipant));

        cancelRegistrationUseCase.execute(
                new CancelRegistrationCommand(eventId, registrationId, registeredParticipant));

        assertFalse(registrationRepository.existsConfirmedRegistration(eventId, registeredParticipant));

        assertTrue(registrationRepository.existsConfirmedRegistration(eventId, firstWaitingParticipant));

        assertFalse(registrationRepository.existsConfirmedRegistration(eventId, secondWaitingParticipant));

        assertEquals(1L, registrationRepository.countConfirmedRegistrations(eventId));

        var firstEntry =
                waitlistRepository.findByIdAndEventId(firstEntryId, eventId).orElseThrow();

        var secondEntry =
                waitlistRepository.findByIdAndEventId(secondEntryId, eventId).orElseThrow();

        assertEquals(WaitlistStatus.PROMOTED, firstEntry.status());
        assertEquals(WaitlistStatus.WAITING, secondEntry.status());
    }

    @Test
    void shouldPreventDirectRegistrationFromBypassingWaitlist() {
        var waitingParticipant = UUID.randomUUID();

        waitlistRepository.save(WaitlistEntry.join(eventId, waitingParticipant, clock.instant()));

        var exception = assertThrows(
                RegistrationRejectedException.class,
                () -> registerParticipantUseCase.execute(new RegisterParticipantCommand(eventId, UUID.randomUUID())));

        assertEquals(RegistrationRejectedException.Reason.WAITLIST_PRIORITY, exception.getReason());
    }
}
