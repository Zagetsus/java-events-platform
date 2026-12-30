package io.github.zagetsus.events.notifications;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.KafkaTestConfiguration;
import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.infrastructure.adapter.out.kafka.KafkaIntegrationEventPublisher;
import io.github.zagetsus.events.notifications.application.port.out.NotificationRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;

@SpringBootTest(
        properties = {
            "notifications.enabled=true",
            "notifications.retry-delay=100ms",
            "outbox.publisher.topic=notifications.input",
            "outbox.publisher.partitions=1",
            "notifications.dead-letter-topic=notifications.invalid"
        })
@Import({PostgresTestConfiguration.class, KafkaTestConfiguration.class})
class NotificationKafkaIntegrationTest {
    private static final String SOURCE = "notifications.input";
    private static final String DLT = "notifications.invalid";
    private static final Duration TIMEOUT = Duration.ofSeconds(25);

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private KafkaAdmin kafkaAdmin;

    @Autowired
    private MeterRegistry registry;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    @MockitoSpyBean
    private KafkaTemplate<?, ?> template;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @MockitoSpyBean
    private NotificationRepository repository;

    private final UUID eventId = UUID.randomUUID();
    private final UUID messageId = UUID.randomUUID();
    private final UUID recipient = UUID.randomUUID();

    private Admin admin;

    @BeforeEach
    void setUp() {
        admin = Admin.create(kafkaAdmin.getConfigurationProperties());
    }

    @AfterEach
    void cleanUp() {
        admin.close(Duration.ofSeconds(5));
        jdbc.sql("DELETE FROM notifications WHERE message_id = ?")
                .param(messageId)
                .update();
        jdbc.sql("DELETE FROM notification_inbox WHERE message_id = ?")
                .param(messageId)
                .update();
    }

    @ParameterizedTest
    @CsvSource({
        "event.created,IGNORED",
        "event.cancelled,EVENT_CANCELLED",
        "registration.confirmed,REGISTRATION_CONFIRMED",
        "registration.cancelled,REGISTRATION_CANCELLED",
        "waitlist.joined,WAITLIST_JOINED",
        "waitlist.withdrawn,WAITLIST_WITHDRAWN",
        "waitlist.promoted,WAITLIST_PROMOTED"
    })
    void shouldConsumePublisherContracts(String type, String expected) throws Exception {
        var payload = switch (type) {
            case "event.created" -> """
                    {"organizerId":"%s","title":"Test","startsAt":"2030-01-01T12:00:00Z","capacity":5}
                    """.formatted(recipient);
            case "event.cancelled" -> """
                    {"organizerId":"%s"}
                    """.formatted(recipient);
            case "registration.confirmed", "registration.cancelled" -> """
                    {"participantId":"%s","registrationId":"%s"}
                    """.formatted(recipient, UUID.randomUUID());
            case "waitlist.promoted" -> """
                    {"participantId":"%s","registrationId":"%s","waitlistEntryId":"%s"}
                    """.formatted(recipient, UUID.randomUUID(), UUID.randomUUID());
            default -> """
                    {"participantId":"%s","waitlistEntryId":"%s"}
                    """.formatted(recipient, UUID.randomUUID());
        };
        var publisher = new KafkaIntegrationEventPublisher(kafka, SOURCE, TIMEOUT);
        var message = new IntegrationEvent(messageId, eventId, type, 1, Instant.now(), payload);
        publisher.publish(message);
        publisher.publish(message);
        awaitConsumption();

        assertEquals(1, claims());
        var rows = jdbc.sql("SELECT notification_type, recipient_id FROM notifications WHERE message_id = ?")
                .param(messageId)
                .query((rs, _) -> rs.getString(1) + ":" + rs.getString(2))
                .list();
        assertEquals("IGNORED".equals(expected) ? List.of() : List.of(expected + ":" + recipient), rows);
    }

    @Test
    void shouldRetryDatabaseRollbackBeforeCommittingOffset() throws Exception {
        var target = AopTestUtils.<NotificationRepository>getUltimateTargetObject(repository);
        var retry = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var blockRetry = doThrow(new DataAccessResourceFailureException("Injected rollback"));
        blockRetry
                .doAnswer(call -> {
                    retry.countDown();
                    assertTrue(release.await(20, SECONDS));
                    return call.callRealMethod();
                })
                .when(target)
                .save(any(), any(), any());

        var offset = send(cancelled(1));
        try {
            assertTrue(retry.await(20, SECONDS));
            assertEquals(0, claims());
            assertTrue(committed() <= offset);
        } finally {
            release.countDown();
        }
        awaitConsumption();
        assertEquals(1, claims());
        assertEquals(
                1,
                jdbc.sql("SELECT COUNT(*) FROM notifications WHERE message_id = ?")
                        .param(messageId)
                        .query(Integer.class)
                        .single());
    }

    @Test
    void shouldRetryUnacknowledgedDeadLetterBeforeOffsetRecovery() throws Exception {
        var pending = new CompletableFuture<SendResult<String, String>>();
        var attempted = new CountDownLatch(1);
        var intercept = doAnswer(_ -> {
            attempted.countDown();
            return pending;
        });
        intercept.doCallRealMethod().when(kafka).send(ArgumentMatchers.<ProducerRecord<String, String>>any());

        var published = registry.counter("events.notifications.deadletter.total", "outcome", "published");
        var failed = registry.counter("events.notifications.deadletter.total", "outcome", "failed");
        double successes = published.count();
        double failures = failed.count();
        var invalid = cancelled(2);
        var offset = send(invalid);
        try {
            assertTrue(attempted.await(20, SECONDS));
            assertEquals(successes, published.count());
            assertTrue(committed() <= offset);
        } finally {
            pending.completeExceptionally(new IllegalStateException("Failed acknowledgment"));
        }
        send("{");
        awaitConsumption();
        assertEquals(0, claims());
        assertEquals(successes + 2, published.count());
        assertEquals(failures + 1, failed.count());

        try (var consumer = consumers.createConsumer(UUID.randomUUID().toString(), "dlt")) {
            var partition = new TopicPartition(DLT, 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            var values = new ArrayList<String>();
            long deadline = System.nanoTime() + TIMEOUT.toNanos();
            while (values.size() < 2 && System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(250))) {
                    if (eventId.toString().equals(record.key())) {
                        assertNotNull(record.headers().lastHeader("failure-reason"));
                        assertNotNull(record.headers().lastHeader("source-offset"));
                        values.add(record.value());
                    }
                }
            }
            assertEquals(List.of(invalid, "{"), values);
        }
    }

    private String cancelled(int version) {
        return """
                {"id":"%s","eventId":"%s","type":"event.cancelled","version":%d,
                 "occurredAt":"2026-12-30T10:00:00Z","payload":{"organizerId":"%s"}}
                """.formatted(messageId, eventId, version, recipient);
    }

    private long send(String message) throws Exception {
        return kafka.send(SOURCE, eventId.toString(), message)
                .get(15, SECONDS)
                .getRecordMetadata()
                .offset();
    }

    private int claims() {
        return jdbc.sql("SELECT COUNT(*) FROM notification_inbox WHERE message_id = ?")
                .param(messageId)
                .query(Integer.class)
                .single();
    }

    private void awaitConsumption() throws Exception {
        var partition = new TopicPartition(SOURCE, 0);
        try (var consumer = consumers.createConsumer(UUID.randomUUID().toString(), "end")) {
            long end = consumer.endOffsets(List.of(partition), TIMEOUT).get(partition);
            await().atMost(TIMEOUT).until(() -> committed() >= end);
        }
    }

    private long committed() throws Exception {
        var offset = admin.listConsumerGroupOffsets("events-notifications-v1")
                .partitionsToOffsetAndMetadata()
                .get(5, SECONDS)
                .get(new TopicPartition(SOURCE, 0));
        return offset == null ? -1 : offset.offset();
    }
}
