package io.github.zagetsus.events.messaging;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher.PublicationFailure;
import io.github.zagetsus.events.messaging.application.port.out.PublicationRepository;
import io.github.zagetsus.events.messaging.application.usecase.PublishOutboxService;
import io.github.zagetsus.events.messaging.infrastructure.adapter.in.OutboxPoller;
import io.github.zagetsus.events.messaging.infrastructure.observability.OutboxBacklog;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PublishOutboxServiceTest {
    private final PublicationRepository repository = mock(PublicationRepository.class);
    private final IntegrationEventPublisher sender = mock(IntegrationEventPublisher.class);
    private final Clock clock = mock(Clock.class);
    private final Instant start = Instant.EPOCH;
    private final IntegrationEvent event =
            new IntegrationEvent(UUID.randomUUID(), UUID.randomUUID(), "event.created", 1, start, "{}");
    private final PublishOutboxService service =
            new PublishOutboxService(repository, sender, clock, Duration.ofSeconds(2), Duration.ofSeconds(9));

    private void prepare(long attempts) {
        when(clock.instant()).thenReturn(start, start.plusSeconds(10));
        when(repository.lockNext(start)).thenReturn(Optional.of(new PublicationRepository.Pending(event, attempts)));
    }

    @ParameterizedTest
    @CsvSource({"0,2", "1,4", "2,8", "3,9", "10000,9"})
    void shouldBackOffFromFailureCompletion(long attempts, long seconds) throws Exception {
        prepare(attempts);
        doThrow(new PublicationFailure("timeout", null)).when(sender).publish(event);
        assertTrue(service.publishOne());
        var end = start.plusSeconds(10);
        verify(repository).scheduleRetry(event.id(), end, end.plusSeconds(seconds), "timeout");
    }

    @Test
    void shouldRestoreInterruptAndAbort() throws Exception {
        prepare(0);
        doThrow(new InterruptedException()).when(sender).publish(event);
        try {
            assertThrows(IllegalStateException.class, service::publishOne);
            assertTrue(Thread.currentThread().isInterrupted());
            verify(repository).lockNext(start);
            verifyNoMoreInteractions(repository);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldLimitWorkPerCycle() {
        var relay = mock(PublishOutboxUseCase.class);
        when(relay.publishOne()).thenReturn(true);
        var backlog = mock(OutboxBacklog.class);
        new OutboxPoller(relay, 3, backlog).poll();
        verify(backlog).refreshIfDue();
        verify(relay, times(3)).publishOne();
    }
}
