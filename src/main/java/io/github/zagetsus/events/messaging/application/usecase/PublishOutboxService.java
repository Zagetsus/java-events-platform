package io.github.zagetsus.events.messaging.application.usecase;

import io.github.zagetsus.events.messaging.application.port.in.PublishOutboxUseCase;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher;
import io.github.zagetsus.events.messaging.application.port.out.IntegrationEventPublisher.PublicationFailure;
import io.github.zagetsus.events.messaging.application.port.out.PublicationRepository;
import java.time.Clock;
import java.time.Duration;

public record PublishOutboxService(
        PublicationRepository repository,
        IntegrationEventPublisher publisher,
        Clock clock,
        Duration initialBackoff,
        Duration maxBackoff)
        implements PublishOutboxUseCase {

    @Override
    public boolean publishOne() {
        var pending = repository.lockNext(clock.instant()).orElse(null);
        if (pending == null) {
            return false;
        }

        var message = pending.message();
        try {
            publisher.publish(message);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Outbox publication interrupted", interrupted);
        } catch (PublicationFailure failure) {
            var completed = clock.instant();
            repository.scheduleRetry(
                    message.id(), completed, completed.plus(delay(pending.attempts())), failure.getMessage());
            return true;
        }

        repository.markPublished(message.id(), clock.instant());
        return true;
    }

    private Duration delay(long attempts) {
        long limit = maxBackoff.toMillis();
        long millis = initialBackoff.toMillis();
        for (long i = 0; i < attempts && millis < limit; i++) {
            millis = millis > limit / 2 ? limit : millis * 2;
        }
        return Duration.ofMillis(millis);
    }
}
