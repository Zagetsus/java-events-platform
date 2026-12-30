package io.github.zagetsus.events.messaging.infrastructure.config;

import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.github.zagetsus.events.messaging.application.port.out.PublicationRepository;
import io.github.zagetsus.events.messaging.application.usecase.PublishOutboxService;
import io.github.zagetsus.events.messaging.infrastructure.adapter.in.OutboxPoller;
import io.github.zagetsus.events.messaging.infrastructure.adapter.out.kafka.KafkaIntegrationEventPublisher;
import java.time.Clock;
import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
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
    NewTopic integrationTopic(PublisherSettings settings) {
        return TopicBuilder.name(settings.topic())
                .partitions(settings.partitions())
                .replicas(settings.replicationFactor())
                .build();
    }

    @Bean
    DefaultKafkaProducerFactoryCustomizer publicationTimeouts(PublisherSettings settings) {
        int millis = Math.toIntExact(settings.publicationTimeout().toMillis());
        return factory -> factory.updateConfigs(Map.of(
                ProducerConfig.MAX_BLOCK_MS_CONFIG,
                (long) millis,
                ProducerConfig.LINGER_MS_CONFIG,
                0L,
                ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG,
                millis,
                ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG,
                millis));
    }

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
            PlatformTransactionManager manager) {
        var service = new PublishOutboxService(
                repository, publisher, clock, settings.initialBackoff(), settings.maxBackoff());
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return () -> {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("Outbox publication requires its own transaction");
            }
            return transaction.execute(_ -> service.publishOne());
        };
    }

    @Bean
    @ConditionalOnProperty(name = "outbox.publisher.scheduled", havingValue = "true", matchIfMissing = true)
    OutboxPoller outboxPoller(PublishOutboxUseCase relay, PublisherSettings settings) {
        return new OutboxPoller(relay, settings.maxMessages());
    }
}
