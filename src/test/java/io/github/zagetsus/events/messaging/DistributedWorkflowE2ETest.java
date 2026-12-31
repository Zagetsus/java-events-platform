package io.github.zagetsus.events.messaging;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.JwtTestConfiguration.Tokens;
import io.github.zagetsus.events.KafkaTestConfiguration;
import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher.PublicationFailure;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "management.tracing.sampling.probability=1",
            "management.tracing.export.otlp.enabled=false",
            "outbox.publisher.enabled=true",
            "outbox.publisher.poll-interval=100ms",
            "outbox.publisher.initial-backoff=500ms",
            "outbox.publisher.max-backoff=1s",
            "outbox.publisher.partitions=1",
            "notifications.enabled=true",
            "event.cache.enabled=false"
        })
@Import({PostgresTestConfiguration.class, KafkaTestConfiguration.class, DistributedWorkflowE2ETest.Traces.class})
@DirtiesContext
class DistributedWorkflowE2ETest {
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String TOPIC = "workflow." + UUID.randomUUID();
    private static final String GROUP = TOPIC + ".notifications";
    private static final TopicPartition PARTITION = new TopicPartition(TOPIC, 0);
    private static final Outcome CREATED = new Outcome("event.created", null, null);

    @TestConfiguration(proxyBeanMethods = false)
    static class Traces {
        private final InMemorySpanExporter exporter = InMemorySpanExporter.create();

        @Bean
        SpanProcessor captureWorkflowSpans() {
            return SimpleSpanProcessor.create(exporter);
        }
    }

    @Autowired
    private Traces traces;

    private final List<String> publishedParents = new ArrayList<>();
    private String requestTrace;

    @DynamicPropertySource
    static void isolateKafka(DynamicPropertyRegistry properties) {
        properties.add("management.tracing.export.enabled", () -> true);
        properties.add("management.opentelemetry.enabled", () -> true);
        properties.add("outbox.publisher.topic", () -> TOPIC);
        properties.add("notifications.group-id", () -> GROUP);
        properties.add("notifications.dead-letter-topic", () -> TOPIC + ".dlt");
    }

    @Autowired
    private Tokens tokens;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ConsumerFactory<String, String> consumers;

    @Autowired
    private KafkaAdmin kafkaAdmin;

    @Autowired
    private MeterRegistry registry;

    @MockitoSpyBean
    private IntegrationEventPublisher publisher;

    private final UUID organizer = UUID.randomUUID();
    private final UUID participant = UUID.randomUUID();
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newHttpClient();
    private Consumer<String, String> observer;
    private long start;
    private UUID eventId;
    private String path;

    @BeforeEach
    void createEvent() throws Exception {
        observer = consumers.createConsumer(UUID.randomUUID().toString(), "observer");
        observer.assign(List.of(PARTITION));
        start = endOffset();
        observer.seek(PARTITION, start);
        var body = """
                {"organizerId":"%s","title":"Workflow","capacity":1,"startsAt":"%s"}
                """.formatted(organizer, Instant.now().plusSeconds(3600));
        eventId = createdId(request(organizer, "POST", "", body, 201));
        path = "/" + eventId;
    }

    @AfterEach
    void cleanUp() {
        http.close();
        if (observer != null) {
            observer.close(Duration.ofSeconds(5));
        }
        if (eventId != null) {
            jdbc.sql("""
                    DELETE FROM notifications WHERE message_id IN
                    (SELECT message_id FROM notification_inbox WHERE event_id = ?)
                    """).param(eventId).update();
            for (var table : List.of("notification_inbox", "outbox_messages", "waitlist_entries", "registrations")) {
                jdbc.sql("DELETE FROM " + table + " WHERE event_id = ?")
                        .param(eventId)
                        .update();
            }
            jdbc.sql("DELETE FROM events WHERE id = ?").param(eventId).update();
        }
    }

    @Test
    void participationLifecyclePreservesOrderAndRecipients() throws Exception {
        var b = UUID.randomUUID();
        var c = UUID.randomUUID();
        var registration = register();
        reject(b, "CAPACITY_REACHED");
        var promoted = join(b);
        request(participant, "DELETE", path + "/registrations/" + registration, "", 204);
        assertRegistration(b, "CONFIRMED");
        var withdrawn = join(c);
        request(c, "DELETE", path + "/waitlist/" + withdrawn, "", 204);
        request(organizer, "POST", path + "/cancel", "", 204);
        reject(c, "EVENT_NOT_OPEN");

        assertEquals(
                "CANCELLED",
                json.readTree(request(organizer, "GET", path, "", 200))
                        .get("status")
                        .asString());
        assertRegistration(participant, "CANCELLED");
        assertRegistration(b, "CANCELLED");
        assertEquals("PROMOTED", waitlistStatus(promoted));
        assertEquals("WITHDRAWN", waitlistStatus(withdrawn));
        verifyDelivery(
                List.of(
                        CREATED,
                        new Outcome("registration.confirmed", "REGISTRATION_CONFIRMED", participant),
                        new Outcome("waitlist.joined", "WAITLIST_JOINED", b),
                        new Outcome("registration.cancelled", "REGISTRATION_CANCELLED", participant),
                        new Outcome("waitlist.promoted", "WAITLIST_PROMOTED", b),
                        new Outcome("waitlist.joined", "WAITLIST_JOINED", c),
                        new Outcome("waitlist.withdrawn", "WAITLIST_WITHDRAWN", c),
                        new Outcome("event.cancelled", "EVENT_CANCELLED", organizer)),
                false);
    }

    @Test
    void scheduledRetryRecoversFromPublisherPortFailure() throws Exception {
        awaitPublished(1);
        var failing = new AtomicBoolean(true);
        var stub = doAnswer(call -> {
            if (failing.get()) {
                throw new PublicationFailure("injected", null);
            }
            return call.callRealMethod();
        });
        stub.when(publisher).publish(argThat(m -> eventId.equals(m.eventId())));
        register();
        assertRegistration(participant, "CONFIRMED");
        var id = confirmationId();
        await().atMost(TIMEOUT)
                .until(() -> jdbc.sql("""
                SELECT published_at IS NULL AND attempt_count > 0 AND last_error = 'injected'
                       AND next_attempt_at > last_attempt_at FROM outbox_messages WHERE id = ?
                """).param(id).query(Boolean.class).single());
        failing.set(false);
        verifyConfirmation(id, false);
    }

    @Test
    void rollbackAfterAcknowledgmentRedeliversWithoutDuplicatingNotification() throws Exception {
        awaitPublished(1);
        var first = new AtomicBoolean(true);
        var retry = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var stub = doAnswer(call -> {
            if (!first.getAndSet(false)) {
                retry.countDown();
                assertTrue(release.await(30, SECONDS));
                return call.callRealMethod();
            }
            call.callRealMethod();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    jdbc.sql("SELECT 1 / 0").query(Integer.class).single();
                }
            });
            return null;
        });
        stub.when(publisher).publish(argThat(m -> eventId.equals(m.eventId())));
        UUID id;
        try {
            register();
            id = confirmationId();
            assertTrue(retry.await(30, SECONDS));
            assertEquals(start + 2, endOffset());
            assertTrue(jdbc.sql("""
                    SELECT published_at IS NULL AND attempt_count = 0 AND next_attempt_at IS NULL
                    FROM outbox_messages WHERE id = ?
                    """).param(id).query(Boolean.class).single());
        } finally {
            release.countDown();
        }
        verifyConfirmation(id, true);
    }

    private void verifyConfirmation(UUID original, boolean replay) {
        verifyDelivery(
                List.of(CREATED, new Outcome("registration.confirmed", "REGISTRATION_CONFIRMED", participant)), replay);
        assertEquals(original, confirmationId());
        await().atMost(TIMEOUT).untilAsserted(() -> verifyAttemptSpans(original, replay));
    }

    private void verifyAttemptSpans(UUID original, boolean replay) {
        var stored = jdbc.sql("SELECT traceparent FROM outbox_messages WHERE id = ?")
                .param(original)
                .query(String.class)
                .single();
        assertNotNull(stored);
        assertEquals(requestTrace, stored.split("-")[1]);
        String parent = stored.split("-")[2];
        var spans = traces.exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getTraceId().equals(requestTrace))
                .toList();
        assertTrue(spans.stream().anyMatch(span -> span.getKind() == SpanKind.SERVER));
        assertTrue(spans.stream().anyMatch(span -> span.getSpanId().equals(parent)));
        var attempts = spans.stream()
                .filter(span -> span.getName().equals("outbox.publish"))
                .toList();
        assertTrue(attempts.size() >= 2);
        assertEquals(
                attempts.size(),
                attempts.stream().map(span -> span.getSpanId()).distinct().count());
        assertTrue(attempts.stream().allMatch(span -> span.getParentSpanId().equals(parent)));
        assertEquals(StatusCode.ERROR, attempts.getFirst().getStatus().getStatusCode());
        assertNotEquals(StatusCode.ERROR, attempts.getLast().getStatus().getStatusCode());

        // The first delivery is event.created from a separate HTTP request.
        assertNotEquals(requestTrace, publishedParents.getFirst().split("-")[1]);
        var delivered = publishedParents.subList(1, publishedParents.size());
        assertEquals(replay ? 2 : 1, delivered.stream().distinct().count());
        for (String header : delivered) {
            assertEquals(requestTrace, header.split("-")[1]);
            String producer = header.split("-")[2];
            assertTrue(attempts.stream().anyMatch(span -> span.getSpanId().equals(producer)));
            assertTrue(spans.stream()
                    .anyMatch(span -> span.getName().equals("notifications.process")
                            && span.getParentSpanId().equals(producer)));
        }
    }

    private void awaitPublished(int count) {
        await().atMost(TIMEOUT)
                .until(() -> jdbc.sql("""
                SELECT count(*) FROM outbox_messages WHERE event_id = ? AND published_at IS NOT NULL
                """).param(eventId).query(Integer.class).single() == count);
    }

    private void verifyDelivery(List<Outcome> expected, boolean replay) {
        awaitPublished(expected.size());
        var messages = new ArrayList<>(jdbc.sql("""
                SELECT id, event_type FROM outbox_messages WHERE event_id = ? ORDER BY outbox_sequence
                """)
                .param(eventId)
                .query((rs, _) -> new Message(rs.getObject(1, UUID.class), rs.getString(2)))
                .list());
        assertEquals(expected.size(), messages.size());
        if (replay) {
            messages.add(messages.getLast());
        }
        long end = endOffset();
        assertEquals(start + messages.size(), end);
        var received = new ArrayList<Message>();
        await().atMost(TIMEOUT).until(() -> {
            for (var record : observer.poll(Duration.ofMillis(200))) {
                assertEquals(eventId.toString(), record.key());
                var headers = record.headers();
                assertNull(headers.lastHeader("baggage"));
                assertNull(headers.lastHeader("tracestate"));
                var trace = headers.lastHeader("traceparent");
                assertNotNull(trace);
                publishedParents.add(new String(trace.value(), StandardCharsets.US_ASCII));
                var envelope = json.readTree(record.value());
                assertFalse(envelope.has("traceparent"));
                assertFalse(envelope.get("payload").has("traceparent"));
                assertEquals(eventId.toString(), envelope.get("eventId").asString());
                received.add(new Message(
                        UUID.fromString(envelope.get("id").asString()),
                        envelope.get("type").asString()));
            }
            return received.size() >= messages.size();
        });
        assertEquals(messages, received);
        assertNotNull(registry.get("events.outbox.pending").gauge());
        for (var meter : registry.getMeters()) {
            var name = meter.getId().getName();
            if (name.startsWith("events.outbox.") || name.startsWith("events.notifications.")) {
                for (var tag : meter.getId().getTags()) {
                    assertTrue(List.of("application", "outcome").contains(tag.getKey()), name);
                }
            }
        }

        // Wait for the consumer to commit even the duplicate offset before checking cardinality.
        try (var admin = Admin.create(kafkaAdmin.getConfigurationProperties())) {
            await().atMost(TIMEOUT).until(() -> {
                var offset = admin.listConsumerGroupOffsets(GROUP)
                        .partitionsToOffsetAndMetadata()
                        .get(5, SECONDS)
                        .get(PARTITION);
                return offset != null && offset.offset() == end;
            });
        }
        assertEquals(
                expected.size(),
                jdbc.sql("SELECT count(*) FROM notification_inbox WHERE event_id = ?")
                        .param(eventId)
                        .query(Integer.class)
                        .single());
        assertEquals(
                expected,
                jdbc.sql("""
                SELECT i.event_type, n.notification_type, n.recipient_id
                FROM outbox_messages o JOIN notification_inbox i
                  ON i.message_id = o.id AND i.event_id = o.event_id AND i.event_type = o.event_type
                LEFT JOIN notifications n ON n.message_id = i.message_id
                WHERE o.event_id = ? ORDER BY o.outbox_sequence
                """)
                        .param(eventId)
                        .query((rs, _) -> new Outcome(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class)))
                        .list());
    }

    private long endOffset() {
        return observer.endOffsets(List.of(PARTITION), TIMEOUT).get(PARTITION);
    }

    private UUID confirmationId() {
        return jdbc.sql("""
                SELECT id FROM outbox_messages WHERE event_id = ? AND event_type = 'registration.confirmed'
                """).param(eventId).query(UUID.class).single();
    }

    private void assertRegistration(UUID person, String status) {
        assertEquals(
                status,
                jdbc.sql("SELECT status FROM registrations WHERE event_id = ? AND participant_id = ?")
                        .params(eventId, person)
                        .query(String.class)
                        .single());
    }

    private String waitlistStatus(UUID id) {
        return jdbc.sql("SELECT status FROM waitlist_entries WHERE id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    private UUID register() throws Exception {
        return createdId(request(participant, "POST", path + "/registrations", body(participant), 201));
    }

    private UUID join(UUID person) throws Exception {
        return createdId(request(person, "POST", path + "/waitlist", body(person), 201));
    }

    private void reject(UUID person, String reason) throws Exception {
        var response = request(person, "POST", path + "/registrations", body(person), 409);
        assertEquals(reason, json.readTree(response).get("reason").asString());
    }

    private String body(UUID person) {
        return "{\"participantId\":\"" + person + "\"}";
    }

    private UUID createdId(String response) {
        return UUID.fromString(json.readTree(response).get("id").asString());
    }

    private String request(UUID actor, String method, String suffix, String body, int expected) throws Exception {
        var uri = URI.create("http://localhost:" + port + "/api/v1/events" + suffix);
        requestTrace = UUID.randomUUID().toString().replace("-", "");
        var request = HttpRequest.newBuilder(uri)
                .header("traceparent", "00-" + requestTrace + "-0123456789abcdef-01")
                .header("baggage", "test=discard")
                .header("tracestate", "test=discard")
                .timeout(TIMEOUT)
                .header("Authorization", tokens.bearer(actor, actor.equals(organizer) ? "ORGANIZER" : "PARTICIPANT"))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), response.body());
        return response.body();
    }

    private record Message(UUID id, String type) {}

    private record Outcome(String type, String notification, UUID recipient) {}
}
