package io.github.zagetsus.events.messaging.infrastructure.config;

import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.github.zagetsus.events.messaging.application.port.out.PublicationRepository;
import io.github.zagetsus.events.messaging.application.usecase.PublishOutboxService;
import io.github.zagetsus.events.messaging.infrastructure.adapter.in.OutboxPoller;
import io.github.zagetsus.events.messaging.infrastructure.adapter.out.kafka.KafkaIntegrationEventPublisher;
import io.github.zagetsus.events.messaging.infrastructure.observability.OutboxBacklog;
import io.github.zagetsus.events.messaging.infrastructure.observability.PublicationAttempt;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Tracer;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "outbox.publisher.enabled", havingValue = "true")
@EnableConfigurationProperties(PublisherSettings.class)
@EnableScheduling
public class PublisherConfiguration {

    @Bean
    IntegrationEventPublisher publisher(KafkaTemplate<String, String> kafka, PublisherSettings settings) {
        return new KafkaIntegrationEventPublisher(kafka, settings.topic(), settings.publicationTimeout());
    }

    @Bean
    PublishOutboxUseCase publishOutbox(
            PublicationRepository repository,
            IntegrationEventPublisher publisher,
            Clock clock,
            PublisherSettings settings,
            PlatformTransactionManager manager,
            Tracer tracer,
            MeterRegistry registry) {
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return () -> {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("Outbox publication requires its own transaction");
            }
            var attempt = new PublicationAttempt(publisher, registry, tracer);
            var service = new PublishOutboxService(
                    repository, attempt, clock, settings.initialBackoff(), settings.maxBackoff());
            try {
                return transaction.execute(_ -> {
                    TransactionSynchronizationManager.registerSynchronization(attempt);
                    return service.publishOne();
                });
            } catch (RuntimeException failure) {
                attempt.failed();
                throw failure;
            }
        };
    }

    @Bean
    @ConditionalOnProperty(name = "outbox.publisher.scheduled", havingValue = "true", matchIfMissing = true)
    OutboxPoller outboxPoller(
            PublishOutboxUseCase relay,
            PublisherSettings settings,
            JdbcClient jdbc,
            Clock clock,
            MeterRegistry registry) {
        return new OutboxPoller(relay, settings.maxMessages(), new OutboxBacklog(jdbc, clock, registry));
    }
}
