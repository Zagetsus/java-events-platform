package io.github.zagetsus.events.notifications;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class NotificationInboxIntegrationTest {
    @Autowired
    private ProcessNotificationUseCase processor;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MeterRegistry registry;

    @Autowired
    private PlatformTransactionManager manager;

    private double processed(String outcome) {
        return registry.counter("events.notifications.processing.total", "outcome", outcome)
                .count();
    }

    @Test
    void shouldNotSampleWhenPublisherDisabled() {
        assertNull(registry.find("events.outbox.pending").gauge());
        assertNull(registry.find("events.outbox.oldest.pending.age").gauge());
    }

    @Test
    void shouldDistinguishIgnoredFromDuplicate() {
        var event =
                new NotificationEvent(messageId, eventId, "event.created", 1, Instant.EPOCH, UUID.randomUUID(), null);
        double ignored = processed("ignored");
        double duplicates = processed("duplicate");
        processor.process(event);
        processor.process(event);
        assertEquals(ignored + 1, processed("ignored"));
        assertEquals(duplicates + 1, processed("duplicate"));
        assertEquals(
                ignored + 1,
                registry.get("events.notifications.processing.duration")
                        .tag("outcome", "ignored")
                        .timer()
                        .count());
    }

    @Test
    void shouldWaitForOuterTransactionCompletion() {
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        double created = processed("created");
        double failed = processed("failed");
        transaction.executeWithoutResult(status -> {
            processor.process(confirmation(UUID.randomUUID()));
            assertEquals(created, processed("created"));
            status.setRollbackOnly();
        });
        assertEquals(created, processed("created"));
        assertEquals(failed + 1, processed("failed"));
        assertCounts(0);
    }

    private final UUID messageId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM notifications WHERE message_id = ?")
                .param(messageId)
                .update();
        jdbc.sql("DELETE FROM notification_inbox WHERE message_id = ?")
                .param(messageId)
                .update();
    }

    @Test
    void shouldRollBackClaimWhenInsertFailsAndAllowReprocessing() {
        double created = processed("created");
        double failed = processed("failed");
        var invalid = confirmation(null);
        assertThrows(DataIntegrityViolationException.class, () -> processor.process(invalid));
        assertCounts(0);
        assertEquals(created, processed("created"));
        assertEquals(failed + 1, processed("failed"));
        var valid = confirmation(UUID.randomUUID());
        processor.process(valid);
        processor.process(valid);
        assertCounts(1);
        assertEquals(created + 1, processed("created"));
    }

    @Test
    void shouldClaimConcurrentDuplicatesOnlyOnce() throws Exception {
        var message = confirmation(UUID.randomUUID());
        var start = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> {
                start.await(10, SECONDS);
                processor.process(message);
                return null;
            });
            start.await(10, SECONDS);
            processor.process(message);
            first.get(10, SECONDS);
        }
        assertCounts(1);
    }

    private NotificationEvent confirmation(UUID recipient) {
        return new NotificationEvent(messageId, eventId, "registration.confirmed", 1, Instant.EPOCH, null, recipient);
    }

    private void assertCounts(int expected) {
        assertEquals(
                expected,
                jdbc.sql("SELECT COUNT(*) FROM notification_inbox WHERE message_id = ?")
                        .param(messageId)
                        .query(Integer.class)
                        .single());
        assertEquals(
                expected,
                jdbc.sql("SELECT COUNT(*) FROM notifications WHERE message_id = ?")
                        .param(messageId)
                        .query(Integer.class)
                        .single());
    }
}
