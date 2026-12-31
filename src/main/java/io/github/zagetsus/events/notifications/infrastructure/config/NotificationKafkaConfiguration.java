package io.github.zagetsus.events.notifications.infrastructure.config;

import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
import io.github.zagetsus.events.notifications.infrastructure.adapter.in.kafka.NotificationListener;
import io.github.zagetsus.events.notifications.infrastructure.adapter.out.kafka.DeadLetterPublisher;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Tracer;
import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "notifications.enabled", havingValue = "true")
public class NotificationKafkaConfiguration {
    @Bean
    NewTopic notificationDeadLetterTopic(
            @Value("${notifications.dead-letter-topic}") String topic,
            @Value("${outbox.publisher.topic}") String source,
            @Value("${outbox.publisher.replication-factor}") short replicas) {
        if (topic.isBlank() || topic.equals(source)) {
            throw new IllegalArgumentException("A distinct dead-letter topic is required");
        }
        return TopicBuilder.name(topic).partitions(1).replicas(replicas).build();
    }

    @Bean
    DeadLetterPublisher deadLetterPublisher(
            KafkaTemplate<String, String> kafka,
            @Value("${notifications.dead-letter-topic}") String topic,
            @Value("${notifications.dead-letter-timeout}") Duration timeout,
            MeterRegistry registry) {
        if (timeout.toMillis() < 1) {
            throw new IllegalArgumentException("Dead-letter timeout must be positive");
        }
        return new DeadLetterPublisher(kafka, topic, timeout, registry);
    }

    @Bean
    NotificationListener notificationListener(
            ProcessNotificationUseCase processor, DeadLetterPublisher deadLetters, Tracer tracer) {
        return new NotificationListener(processor, deadLetters, tracer);
    }

    @Bean
    ConcurrentKafkaListenerContainerFactory<String, String> notificationListenerFactory(
            ConsumerFactory<String, String> consumers, @Value("${notifications.retry-delay}") Duration delay) {
        if (delay.toMillis() < 1) {
            throw new IllegalArgumentException("Retry delay must be positive");
        }
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(consumers);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.getContainerProperties().setSyncCommits(true);
        // Only the decoder classifies poison records. Every exception escaping the listener must retry.
        var errors = new DefaultErrorHandler(new FixedBackOff(delay.toMillis(), FixedBackOff.UNLIMITED_ATTEMPTS));
        errors.setClassifications(Map.of(), true);
        factory.setCommonErrorHandler(errors);
        return factory;
    }
}
