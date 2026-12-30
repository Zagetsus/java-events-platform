package io.github.zagetsus.events.event.infrastructure.cache;

import io.github.zagetsus.events.event.application.model.EventDetails;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "event.cache.enabled", havingValue = "true")
public class RedisEventCache {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisEventCache.class);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisEventCache(StringRedisTemplate redis, @Value("${event.cache.ttl}") Duration ttl) {
        if (ttl.toMillis() < 1) {
            throw new IllegalArgumentException("Event cache TTL must be at least one millisecond");
        }
        this.redis = redis;
        this.ttl = ttl;
    }

    public EventDetails get(UUID id, GetEventUseCase query) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return query.execute(id);
        }
        var key = key(id);
        String value;
        try {
            value = redis.opsForValue().get(key);
        } catch (RuntimeException failure) {
            LOGGER.warn("Event cache read failed for {}", id, failure);
            // Avoid a second Redis timeout on the same request.
            return query.execute(id);
        }
        if (value != null) {
            try {
                var cached = JSON.readValue(value, EventDetails.class);
                if (cached.id().equals(id)
                        && cached.capacity() > 0
                        && !cached.title().isBlank()) {
                    return cached;
                }
            } catch (RuntimeException failure) {
                LOGGER.warn("Invalid cached event details for {}", id, failure);
            }
        }

        var details = query.execute(id);
        try {
            redis.opsForValue().set(key, JSON.writeValueAsString(details), ttl);
        } catch (RuntimeException failure) {
            LOGGER.warn("Event cache write failed for {}", id, failure);
        }
        return details;
    }

    public void evictAfterCommit(UUID id) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    redis.delete(key(id));
                } catch (RuntimeException failure) {
                    LOGGER.warn("Event cache eviction failed for {}", id, failure);
                }
            }
        });
    }

    private String key(UUID id) {
        return "events:details:v1:" + id;
    }
}
