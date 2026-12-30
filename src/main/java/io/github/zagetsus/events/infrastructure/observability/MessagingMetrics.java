package io.github.zagetsus.events.infrastructure.observability;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;

public final class MessagingMetrics {
    private MessagingMetrics() {}

    public static void record(MeterRegistry registry, String operation, String outcome, long start) {
        long elapsed = System.nanoTime() - start;
        safely(() -> {
            registry.counter(operation + ".total", "outcome", outcome).increment();
            registry.timer(operation + ".duration", "outcome", outcome).record(elapsed, TimeUnit.NANOSECONDS);
        });
    }

    public static void safely(Runnable measurement) {
        try {
            measurement.run();
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(MessagingMetrics.class).warn("Unable to record messaging telemetry");
        }
    }
}
