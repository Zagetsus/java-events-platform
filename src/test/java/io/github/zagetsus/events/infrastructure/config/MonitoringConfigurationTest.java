package io.github.zagetsus.events.infrastructure.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import io.micrometer.core.instrument.Clock;
import io.micrometer.registry.otlp.AggregationTemporality;
import io.micrometer.registry.otlp.OtlpConfig;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import io.micrometer.registry.otlp.OtlpMetricsSender;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.micrometer.metrics.autoconfigure.export.otlp.OtlpMetricsExportAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class MonitoringConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(OtlpMetricsExportAutoConfiguration.class))
            .withBean(Clock.class, () -> Clock.SYSTEM)
            .withBean(OtlpMetricsSender.class, () -> mock(OtlpMetricsSender.class));

    @Test
    void logsAndTracesAreOptInWithTheSharedCollectorAsDefault() {
        runner.run(context -> {
            var environment = context.getEnvironment();
            assertEquals("false", environment.getProperty("management.tracing.export.otlp.enabled"));
            assertEquals(
                    "http://127.0.0.1:4319/v1/traces",
                    environment.getProperty("management.opentelemetry.tracing.export.otlp.endpoint"));
            assertEquals("logstash", environment.getProperty("logging.structured.format.console"));
            assertNull(environment.getProperty("logging.file.name"));
        });
    }

    @Test
    void localLoggingPreservesConsoleAndCustomTraceDestination() {
        var endpoint = "https://collector.example.test/v1/traces";
        runner.withPropertyValues("spring.profiles.active=local-logs", "OTLP_TRACES_ENDPOINT=" + endpoint)
                .run(context -> {
                    var environment = context.getEnvironment();
                    assertEquals(
                            endpoint, environment.getProperty("management.opentelemetry.tracing.export.otlp.endpoint"));
                    assertEquals("logstash", environment.getProperty("logging.structured.format.console"));
                    assertEquals("logstash", environment.getProperty("logging.structured.format.file"));
                    assertEquals(".monitoring/logs/events.json", environment.getProperty("logging.file.name"));
                    assertEquals("false", environment.getProperty("management.tracing.export.otlp.enabled"));
                    assertTrue(context.getBeansOfType(OtlpMeterRegistry.class).isEmpty());
                });
    }

    @Test
    void traceExportDoesNotEnableMetricExportOrExposeNewEndpoints() {
        runner.withPropertyValues("OTLP_TRACES_ENABLED=true").run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.getBeansOfType(OtlpMeterRegistry.class).isEmpty());
            assertEquals(
                    "health,info,metrics",
                    context.getEnvironment().getProperty("management.endpoints.web.exposure.include"));
        });
    }

    @Test
    void metricsUseTheLocalCollectorAndCumulativeSecondsWhenEnabled() {
        runner.withPropertyValues("OTLP_METRICS_ENABLED=true").run(context -> {
            assertNull(context.getStartupFailure());
            assertNotNull(context.getBean(OtlpMeterRegistry.class));
            var config = context.getBean(OtlpConfig.class);
            assertEquals("http://127.0.0.1:4319/v1/metrics", config.url());
            assertEquals(Duration.ofSeconds(15), config.step());
            assertEquals(TimeUnit.SECONDS, config.baseTimeUnit());
            assertEquals(AggregationTemporality.CUMULATIVE, config.aggregationTemporality());
            assertEquals("false", context.getEnvironment().getProperty("management.tracing.export.otlp.enabled"));
        });
    }
}
