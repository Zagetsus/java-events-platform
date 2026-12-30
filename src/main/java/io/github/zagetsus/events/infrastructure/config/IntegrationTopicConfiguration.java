package io.github.zagetsus.events.infrastructure.config;

import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("${outbox.publisher.enabled:false} or ${notifications.enabled:false}")
public class IntegrationTopicConfiguration {

    @Bean
    DefaultKafkaProducerFactoryCustomizer publicationTimeouts(
            @Value("${outbox.publisher.enabled}") boolean relayEnabled,
            @Value("${outbox.publisher.publication-timeout}") Duration relayTimeout,
            @Value("${notifications.enabled}") boolean notificationsEnabled,
            @Value("${notifications.dead-letter-timeout}") Duration deadLetterTimeout) {
        // Both senders share a producer. Only enabled paths constrain its synchronous blocking time.
        long maxBlock = Math.min(
                relayEnabled ? relayTimeout.toMillis() : Long.MAX_VALUE,
                notificationsEnabled ? deadLetterTimeout.toMillis() : Long.MAX_VALUE);
        if (!relayEnabled) {
            return factory -> factory.updateConfigs(Map.of(ProducerConfig.MAX_BLOCK_MS_CONFIG, maxBlock));
        }
        int millis = Math.toIntExact(relayTimeout.toMillis());
        return factory -> factory.updateConfigs(Map.of(
                ProducerConfig.MAX_BLOCK_MS_CONFIG, maxBlock,
                ProducerConfig.LINGER_MS_CONFIG, 0L,
                ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, millis,
                ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, millis));
    }

    @Bean
    NewTopic integrationTopic(
            @Value("${outbox.publisher.topic}") String topic,
            @Value("${outbox.publisher.partitions}") int partitions,
            @Value("${outbox.publisher.replication-factor}") short replicas) {
        return TopicBuilder.name(topic)
                .partitions(partitions)
                .replicas(replicas)
                .build();
    }
}
