package io.github.zagetsus.events.infrastructure.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;

class IntegrationTopicConfigurationTest {
    @ParameterizedTest
    @CsvSource({"false,100,true,500,500", "true,500,false,100,500", "true,100,true,500,100", "true,500,true,100,100"})
    void shouldBoundBlockingByShortestEnabledTimeout(
            boolean relay, long relayMillis, boolean notifications, long deadLetterMillis, long expected) {
        var factory = new DefaultKafkaProducerFactory<String, String>(Map.of());
        new IntegrationTopicConfiguration()
                .publicationTimeouts(
                        relay, Duration.ofMillis(relayMillis), notifications, Duration.ofMillis(deadLetterMillis))
                .customize(factory);

        assertEquals(expected, factory.getConfigurationProperties().get(ProducerConfig.MAX_BLOCK_MS_CONFIG));
    }
}
