package io.github.zagetsus.events.event.infrastructure.cache;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.PostgresTestConfiguration;
import io.github.zagetsus.events.RedisTestConfiguration;
import io.github.zagetsus.events.event.application.exception.EventNotFoundException;
import io.github.zagetsus.events.event.application.port.in.CancelEventCommand;
import io.github.zagetsus.events.event.application.port.in.CancelEventUseCase;
import io.github.zagetsus.events.event.application.port.in.CreateEventCommand;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.domain.model.EventStatus;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "event.cache.enabled=true")
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class EventCacheIntegrationTest {
    @Autowired
    private CreateEventUseCase create;

    @Autowired
    private GetEventUseCase get;

    @Autowired
    private CancelEventUseCase cancel;

    @Autowired
    private PlatformTransactionManager manager;

    @Autowired
    private JdbcClient jdbc;

    @MockitoSpyBean
    private StringRedisTemplate redis;

    @MockitoSpyBean
    private EventQueryRepository repository;

    @Autowired
    private MeterRegistry meters;

    private final UUID organizerId = UUID.randomUUID();
    private UUID id;
    private String key;
    private TransactionTemplate transaction;

    private double count(String operation, String outcome) {
        var counter = meters.find("events.cache.operations.total")
                .tags("operation", operation, "outcome", outcome)
                .counter();
        return counter == null ? 0 : counter.count();
    }

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        id = create.execute(
                new CreateEventCommand(organizerId, "Cache test", Instant.now().plusSeconds(3600), 3));
        key = "events:details:v1:" + id;
    }

    @AfterEach
    void cleanUp() {
        redis.unlink(key);
        jdbc.sql("DELETE FROM outbox_messages WHERE event_id = ?").param(id).update();
        jdbc.sql("DELETE FROM events WHERE id = ?").param(id).update();
    }

    @Test
    void shouldCacheJsonOnMissAndReloadAfterExpiry() {
        double hits = count("read", "hit");
        double misses = count("read", "miss");
        double writes = count("write", "stored");
        assertFalse(redis.hasKey(key));
        var details = get.execute(id);
        assertTrue(redis.opsForValue().get(key).startsWith("{"));
        var ttl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertTrue(ttl > 0 && ttl <= 30000);
        assertEquals(details, get.execute(id));
        verify(repository).findById(id);

        redis.expire(key, Duration.ofMillis(100));
        await().atMost(Duration.ofSeconds(5)).until(() -> !redis.hasKey(key));
        assertEquals(details, get.execute(id));
        verify(repository, times(2)).findById(id);
        assertEquals(hits + 1, count("read", "hit"));
        assertEquals(misses + 2, count("read", "miss"));
        assertEquals(writes + 2, count("write", "stored"));
        for (var counter : meters.find("events.cache.operations.total").counters()) {
            for (var tag : counter.getId().getTags()) {
                assertTrue(Set.of("application", "operation", "outcome").contains(tag.getKey()));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldBypassCacheAndEvictOnlyOnOuterCommit(boolean rollback) {
        get.execute(id);
        double evictions = count("evict", "removed");
        var original = redis.opsForValue().get(key);
        transaction.executeWithoutResult(status -> {
            cancel.execute(new CancelEventCommand(id, organizerId));
            assertEquals(EventStatus.CANCELLED, get.execute(id).status());
            assertEquals(original, redis.opsForValue().get(key));
            if (rollback) {
                status.setRollbackOnly();
            }
        });
        assertEquals(rollback, redis.hasKey(key));
        assertEquals(evictions + (rollback ? 0 : 1), count("evict", "removed"));
        assertEquals(
                rollback ? EventStatus.OPEN : EventStatus.CANCELLED,
                get.execute(id).status());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnDatabaseResultAndRecordFailedCacheFill() {
        double before = count("write", "failed");
        ValueOperations<String, String> values = mock(ValueOperations.class);
        doReturn(values).when(redis).opsForValue();
        doThrow(new RedisConnectionFailureException("Redis unavailable"))
                .when(values)
                .set(eq(key), anyString(), any(Duration.class));
        assertEquals(EventStatus.OPEN, get.execute(id).status());
        assertEquals(before + 1, count("write", "failed"));
    }

    @Test
    void shouldRecordAbsentEvictionAfterCommit() {
        double before = count("evict", "absent");
        cancel.execute(new CancelEventCommand(id, organizerId));
        assertEquals(before + 1, count("evict", "absent"));
    }

    @Test
    void shouldNotCacheMissingEvents() {
        var missing = UUID.randomUUID();
        assertThrows(EventNotFoundException.class, () -> get.execute(missing));
        assertFalse(redis.hasKey("events:details:v1:" + missing));
    }

    @ParameterizedTest
    @ValueSource(strings = {"broken", "{}", "null"})
    void shouldReplaceCorruptEntries(String corrupt) {
        double before = count("read", "corrupt");
        redis.opsForValue().set(key, corrupt);
        assertEquals(EventStatus.OPEN, get.execute(id).status());
        assertEquals(before + 1, count("read", "corrupt"));
        assertNotEquals(corrupt, redis.opsForValue().get(key));
    }

    @Test
    void shouldReadAndCancelWhenRedisIsUnavailable() {
        double reads = count("read", "failed");
        double evictions = count("evict", "failed");
        var unavailable = new RedisConnectionFailureException("Redis unavailable");
        doThrow(unavailable).when(redis).opsForValue();
        doThrow(unavailable).when(redis).delete(key);
        assertEquals(EventStatus.OPEN, get.execute(id).status());
        cancel.execute(new CancelEventCommand(id, organizerId));
        verify(redis).delete(key);
        assertEquals(reads + 1, count("read", "failed"));
        assertEquals(evictions + 1, count("evict", "failed"));
        assertEquals(EventStatus.CANCELLED, get.execute(id).status());
    }
}
