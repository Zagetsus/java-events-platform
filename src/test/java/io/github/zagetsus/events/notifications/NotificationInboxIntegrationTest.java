package io.github.zagetsus.events.notifications;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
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

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class NotificationInboxIntegrationTest {
    @Autowired
    private ProcessNotificationUseCase processor;

    @Autowired
    private JdbcClient jdbc;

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
        var invalid = confirmation(null);
        assertThrows(DataIntegrityViolationException.class, () -> processor.process(invalid));
        assertCounts(0);
        var valid = confirmation(UUID.randomUUID());
        processor.process(valid);
        processor.process(valid);
        assertCounts(1);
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
