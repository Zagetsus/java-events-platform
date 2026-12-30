package io.github.zagetsus.events.infrastructure.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.zagetsus.events.KafkaTestConfiguration;
import io.github.zagetsus.events.PostgresTestConfiguration;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.KafkaTestUtils;

@SpringBootTest(properties = "spring.kafka.consumer.auto-offset-reset=earliest")
@Import({PostgresTestConfiguration.class, KafkaTestConfiguration.class})
class KafkaInfrastructureIntegrationTest {

    @Autowired
    private KafkaAdmin kafkaAdmin;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    @Test
    void shouldProduceAndConsumeKafkaMessage() throws Exception {
        var topic = "infrastructure.test." + UUID.randomUUID();
        var groupId = "infrastructure-test-" + UUID.randomUUID();
        var key = UUID.randomUUID().toString();
        var payload = "Kafka infrastructure verification";

        kafkaAdmin.createOrModifyTopics(
                TopicBuilder.name(topic).partitions(1).replicas(1).build());

        kafkaTemplate.send(topic, key, payload).get(15, TimeUnit.SECONDS);

        try (var consumer = consumerFactory.createConsumer(groupId, "smoke")) {
            consumer.subscribe(List.of(topic));

            var record = KafkaTestUtils.getSingleRecord(consumer, topic, Duration.ofSeconds(15));

            assertEquals(topic, record.topic());
            assertEquals(key, record.key());
            assertEquals(payload, record.value());
        }
    }
}
