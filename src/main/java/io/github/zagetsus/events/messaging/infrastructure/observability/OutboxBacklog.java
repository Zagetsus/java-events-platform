package io.github.zagetsus.events.messaging.infrastructure.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class OutboxBacklog {
    private final JdbcClient jdbc;
    private final Clock clock;
    private Instant nextSample = Instant.MIN;
    private volatile Snapshot snapshot = new Snapshot(Double.NaN, Double.NaN, Double.NaN);

    public OutboxBacklog(JdbcClient jdbc, Clock clock, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.clock = clock;
        Gauge.builder("events.outbox.pending", this, backlog -> backlog.snapshot.count())
                .baseUnit("messages")
                .register(registry);
        Gauge.builder("events.outbox.sample.timestamp", this, backlog -> backlog.snapshot.timestamp())
                .description("Unix time of the last successful outbox backlog sample")
                .baseUnit("seconds")
                .register(registry);
        Gauge.builder("events.outbox.oldest.pending.age", this, backlog -> backlog.snapshot.age())
                .baseUnit("seconds")
                .register(registry);
    }

    public synchronized void refreshIfDue() {
        var now = clock.instant();
        if (now.isBefore(nextSample)) {
            return;
        }
        nextSample = now.plusSeconds(15);
        try {
            snapshot = jdbc.sql("""
                    SELECT count(*), greatest(0, extract(epoch FROM current_timestamp - min(created_at)))
                    FROM outbox_messages WHERE published_at IS NULL
                    """)
                    .query((rs, _) -> new Snapshot(rs.getLong(1), rs.getDouble(2), now.getEpochSecond()))
                    .single();
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(OutboxBacklog.class)
                    .atWarn()
                    .addKeyValue("reason", "sampling_failed")
                    .log("Outbox backlog unavailable, retaining previous sample");
        }
    }

    private record Snapshot(double count, double age, double timestamp) {}
}
