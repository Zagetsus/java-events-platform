package io.github.zagetsus.events.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.out.EventCancellationRepository;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.registration.application.port.out.RegistrationInvalidationRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.domain.model.Registration;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistInvalidationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class TransactionBoundaryIntegrationTest {

    @Autowired
    private EventRepository events;

    @Autowired
    private EventCancellationRepository cancellations;

    @Autowired
    private RegistrationRepository registrations;

    @Autowired
    private RegistrationInvalidationRepository registrationInvalidation;

    @Autowired
    private WaitlistRepository waitlist;

    @Autowired
    private WaitlistInvalidationRepository waitlistInvalidation;

    private final UUID eventId = UUID.randomUUID();
    private final Instant now = Instant.parse("2030-01-01T10:00:00Z");

    @Test
    void shouldRequireTransactionForEventMutations() {
        var event = Event.create(eventId, UUID.randomUUID(), "Transaction test", now.plusSeconds(60), 1, now);
        assertThrows(IllegalTransactionStateException.class, () -> events.save(event));

        event.cancel();
        assertThrows(IllegalTransactionStateException.class, () -> cancellations.updateStatus(event));
    }

    @Test
    void shouldRequireTransactionForRegistrationMutations() {
        var registration = Registration.confirm(UUID.randomUUID(), eventId, UUID.randomUUID(), now);
        assertThrows(IllegalTransactionStateException.class, () -> registrations.save(registration));

        registration.cancel(now.plusSeconds(60), now);
        assertThrows(IllegalTransactionStateException.class, () -> registrations.updateStatus(registration));
        assertThrows(
                IllegalTransactionStateException.class,
                () -> registrationInvalidation.cancelConfirmedRegistrations(eventId));
    }

    @Test
    void shouldRequireTransactionForWaitlistMutations() {
        var entry = WaitlistEntry.join(eventId, UUID.randomUUID(), now);
        assertThrows(IllegalTransactionStateException.class, () -> waitlist.save(entry));

        entry.withdraw();
        assertThrows(IllegalTransactionStateException.class, () -> waitlist.updateStatus(entry));
        assertThrows(
                IllegalTransactionStateException.class, () -> waitlistInvalidation.invalidateWaitingEntries(eventId));
    }
}
