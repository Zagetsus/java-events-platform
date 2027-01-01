package io.github.zagetsus.events.messaging;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.KafkaTestConfiguration;
import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher.PublicationFailure;
import io.github.zagetsus.events.messaging.infrastructure.config.PublisherSettings;
import io.github.zagetsus.events.messaging.infrastructure.observability.OutboxBacklog;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantCommand;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        properties = {
            "outbox.publisher.enabled=true", "outbox.publisher.scheduled=false",
            "outbox.publisher.initial-backoff=1m", "outbox.publisher.topic=events.test",
            "spring.kafka.consumer.auto-offset-reset=earliest"
        })
@Import({PostgresTestConfiguration.class, KafkaTestConfiguration.class})
class OutboxPublisherIntegrationTest {
    @Autowired
    private PublishOutboxUseCase relay;

    @Autowired
    private CreateEventUseCase create;

    @Autowired
    private RegisterParticipantUseCase register;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    @Autowired
    private PublisherSettings settings;

    @Autowired
    private MeterRegistry registry;

    private double publications(String outcome) {
        return registry.counter("events.outbox.publication.total", "outcome", outcome)
                .count();
    }

    @MockitoSpyBean
    private IntegrationEventPublisher publisher;

    private final List<UUID> events = new ArrayList<>();

    private UUID createEvent() {
        var id = create.execute(
                new CreateEventCommand(UUID.randomUUID(), "Relay", Instant.now().plusSeconds(3600), 2));
        events.add(id);
        return id;
    }

    @AfterEach
    void cleanUp() {
        for (var id : events) {
            jdbc.sql("DELETE FROM outbox_messages WHERE event_id = ?").param(id).update();
            jdbc.sql("DELETE FROM registrations WHERE event_id = ?").param(id).update();
            jdbc.sql("DELETE FROM events WHERE id = ?").param(id).update();
        }
    }

    @Test
    void shouldSamplePendingAndDeferredMessagesTogetherAndRetainLastGoodSample() {
        assertNull(registry.find("events.outbox.pending").gauge());
        assertNull(registry.find("events.outbox.sample.timestamp").gauge());
        var meters = new SimpleMeterRegistry();
        var clock = mock(Clock.class);
        var database = spy(jdbc);
        var backlog = new OutboxBacklog(database, clock, meters);
        var pending = meters.get("events.outbox.pending").gauge();
        var age = meters.get("events.outbox.oldest.pending.age").gauge();
        var sampled = meters.get("events.outbox.sample.timestamp").gauge();
        assertTrue(Double.isNaN(sampled.value()));
        assertTrue(Double.isNaN(pending.value()));
        assertTrue(Double.isNaN(age.value()));
        when(clock.instant()).thenReturn(Instant.EPOCH);
        backlog.refreshIfDue();
        assertEquals(0, pending.value());
        assertEquals(0, age.value());
        assertEquals(0, sampled.value());

        var deferred = createEvent();
        jdbc.sql("""
                UPDATE outbox_messages SET created_at = now() - interval '2 minutes',
                    last_attempt_at = now(), attempt_count = 1, last_error = 'timeout',
                    next_attempt_at = now() + interval '1 minute' WHERE event_id = ?
                """).param(deferred).update();
        createEvent();
        var published = createEvent();
        jdbc.sql("UPDATE outbox_messages SET published_at = now() WHERE event_id = ?")
                .param(published)
                .update();
        backlog.refreshIfDue();
        assertEquals(0, pending.value());
        verify(database).sql(anyString());
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(15));
        backlog.refreshIfDue();
        assertEquals(2, pending.value());
        assertEquals(15, sampled.value());
        double sampledAge = age.value();
        assertEquals(120, sampledAge, 10);
        verify(database, times(2)).sql(anyString());

        doThrow(new IllegalStateException()).when(database).sql(anyString());
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(30));
        backlog.refreshIfDue();
        backlog.refreshIfDue();
        verify(database, times(3)).sql(anyString());
        assertEquals(2, pending.value());
        assertEquals(sampledAge, age.value());
        assertEquals(15, sampled.value());
        verify(database, times(3)).sql(anyString());
        meters.getMeters().forEach(meter -> assertTrue(meter.getId().getTags().isEmpty()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "invalid-parent")
    void shouldPublishExactEnvelopeOnceWithoutValidContext(String parent) {
        var event = createEvent();
        if (parent != null) {
            jdbc.sql("UPDATE outbox_messages SET traceparent = ? WHERE event_id = ?")
                    .params(parent, event)
                    .update();
        } else {
            assertTrue(jdbc.sql("SELECT traceparent IS NULL FROM outbox_messages WHERE event_id = ?")
                    .param(event)
                    .query(Boolean.class)
                    .single());
        }
        var mapper = JsonMapper.builder().build();
        var expected = jdbc.sql("""
                SELECT id, occurred_at, payload FROM outbox_messages WHERE event_id = ?
                """)
                .param(event)
                .query((rs, _) -> {
                    var body = mapper.createObjectNode();
                    body.put("id", rs.getString("id"));
                    body.put("eventId", event.toString());
                    body.put("type", "event.created");
                    body.put("version", 1);
                    body.put(
                            "occurredAt",
                            rs.getObject("occurred_at", OffsetDateTime.class)
                                    .toInstant()
                                    .toString());
                    body.set("payload", mapper.readTree(rs.getString("payload")));
                    return body;
                })
                .single();

        assertTrue(relay.publishOne());
        assertFalse(relay.publishOne());
        assertEquals(1, published(event));
        var record = records(event, 1).getFirst();
        assertEquals(event.toString(), record.key());
        assertEquals(expected, mapper.readTree(record.value()));
    }

    @Test
    void shouldDeferOnlyFailedEventAndRetryOriginalId() throws Exception {
        var event = createEvent();
        var id = firstId(event);
        register.execute(new RegisterParticipantCommand(event, UUID.randomUUID()));
        var other = createEvent();
        doThrow(new PublicationFailure("timeout", null))
                .doCallRealMethod()
                .when(publisher)
                .publish(any());

        double retries = publications("retry_scheduled");
        assertTrue(relay.publishOne());
        assertEquals(retries + 1, publications("retry_scheduled"));
        assertTrue(jdbc.sql("""
                SELECT published_at IS NULL AND attempt_count = 1 AND last_error = 'timeout'
                   AND next_attempt_at = last_attempt_at + INTERVAL '1 minute'
                FROM outbox_messages WHERE id = ?
                """).param(id).query(Boolean.class).single());
        assertTrue(relay.publishOne());
        assertEquals(1, published(other));
        assertFalse(relay.publishOne());
        assertEquals(0, published(event));

        jdbc.sql("""
                UPDATE outbox_messages SET last_attempt_at = now() - interval '2 minutes',
                    next_attempt_at = now() - interval '1 minute' WHERE id = ?
                """).param(id).update();
        assertTrue(relay.publishOne());
        assertTrue(jdbc.sql("""
                SELECT published_at IS NOT NULL AND attempt_count = 2 AND next_attempt_at IS NULL AND last_error IS NULL
                FROM outbox_messages WHERE id = ?
                """).param(id).query(Boolean.class).single());
        assertTrue(relay.publishOne());
        var sent = records(event, 2);
        assertEquals(id, messageId(sent.getFirst()));
        assertNotEquals(id, messageId(sent.getLast()));
    }

    @Test
    void shouldRedeliverAfterAcknowledgmentAndDatabaseRollback() throws Exception {
        var event = createEvent();
        var id = firstId(event);
        var firstSend = doAnswer(call -> {
            call.callRealMethod();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    jdbc.sql("SELECT 1 / 0").query(Integer.class).single();
                }
            });
            return null;
        });
        firstSend.doCallRealMethod().when(publisher).publish(any());

        double successes = publications("published");
        double failures = publications("transaction_failed");
        assertThrows(DataAccessException.class, relay::publishOne);
        assertEquals(successes, publications("published"));
        assertEquals(failures + 1, publications("transaction_failed"));
        assertEquals(0, published(event));
        assertTrue(relay.publishOne());
        assertEquals(successes + 1, publications("published"));
        assertEquals(
                successes + 1,
                registry.get("events.outbox.publication.duration")
                        .tag("outcome", "published")
                        .timer()
                        .count());
        var sent = records(event, 2);
        assertEquals(id, messageId(sent.getFirst()));
        assertEquals(id, messageId(sent.getLast()));
    }

    @Test
    void shouldRollBackOnInterruptWithoutSchedulingRetry() throws Exception {
        var event = createEvent();
        doThrow(new InterruptedException()).when(publisher).publish(any());
        try {
            assertThrows(IllegalStateException.class, relay::publishOne);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        assertTrue(jdbc.sql("""
                SELECT published_at IS NULL AND attempt_count = 0 AND next_attempt_at IS NULL
                FROM outbox_messages WHERE event_id = ?
                """).param(event).query(Boolean.class).single());
    }

    @Test
    void shouldSkipLockedHeadAndItsSuccessor() throws Exception {
        var event = createEvent();
        register.execute(new RegisterParticipantCommand(event, UUID.randomUUID()));
        var other = createEvent();
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var firstSend = doAnswer(call -> {
            locked.countDown();
            assertTrue(release.await(30, SECONDS));
            return call.callRealMethod();
        });
        firstSend.doCallRealMethod().when(publisher).publish(any());

        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(relay::publishOne);
            try {
                assertTrue(locked.await(10, SECONDS));
                assertTrue(workers.submit(relay::publishOne).get(15, SECONDS));
                assertEquals(1, published(other));
                assertFalse(workers.submit(relay::publishOne).get(5, SECONDS));
            } finally {
                release.countDown();
            }
            assertTrue(first.get(15, SECONDS));
        }
        assertEquals(1, published(event));
        assertTrue(relay.publishOne());
        assertEquals(2, published(event));
    }

    private UUID firstId(UUID event) {
        return jdbc.sql("SELECT id FROM outbox_messages WHERE event_id = ? ORDER BY outbox_sequence LIMIT 1")
                .param(event)
                .query(UUID.class)
                .single();
    }

    private int published(UUID event) {
        return jdbc.sql("SELECT count(*) FROM outbox_messages WHERE event_id = ? AND published_at IS NOT NULL")
                .param(event)
                .query(Integer.class)
                .single();
    }

    private UUID messageId(ConsumerRecord<String, String> record) {
        return UUID.fromString(
                JsonMapper.builder().build().readTree(record.value()).get("id").asString());
    }

    private List<ConsumerRecord<String, String>> records(UUID event, int count) {
        try (var consumer = consumers.createConsumer(UUID.randomUUID().toString(), "relay")) {
            consumer.subscribe(List.of(settings.topic()));
            var sent = new ArrayList<ConsumerRecord<String, String>>();
            long deadline = System.nanoTime() + SECONDS.toNanos(20);
            while (sent.size() < count && System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (event.toString().equals(record.key())) {
                        sent.add(record);
                    }
                }
            }
            assertEquals(count, sent.size());
            return sent;
        }
    }
}
