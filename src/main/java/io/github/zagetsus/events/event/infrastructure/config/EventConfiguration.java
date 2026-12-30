package io.github.zagetsus.events.event.infrastructure.config;

import io.github.zagetsus.events.event.application.port.in.CancelEventUseCase;
import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventCancellationRepository;
import io.github.zagetsus.events.event.application.port.out.EventLifecycleEvents;
import io.github.zagetsus.events.event.application.port.out.EventParticipationInvalidator;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.application.usecase.CancelEventService;
import io.github.zagetsus.events.event.application.usecase.CreateEventService;
import io.github.zagetsus.events.event.application.usecase.GetEventService;
import io.github.zagetsus.events.event.infrastructure.cache.RedisEventCache;
import io.github.zagetsus.events.event.infrastructure.observability.EventCancellationObservability;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class EventConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public CreateEventUseCase createEventUseCase(
            EventRepository eventRepository,
            Clock clock,
            EventLifecycleEvents lifecycleEvents,
            PlatformTransactionManager transactionManager) {

        var service = new CreateEventService(eventRepository, clock, lifecycleEvents);

        var transactionTemplate = new TransactionTemplate(transactionManager);

        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);

        return command -> Objects.requireNonNull(transactionTemplate.execute(_ -> service.execute(command)));
    }

    @Bean
    public GetEventUseCase getEventUseCase(EventQueryRepository eventQueryRepository, Optional<RedisEventCache> cache) {
        var query = new GetEventService(eventQueryRepository);
        return cache.<GetEventUseCase>map(redis -> id -> redis.get(id, query)).orElse(query);
    }

    @Bean
    public CancelEventUseCase cancelEventUseCase(
            EventCancellationRepository eventRepository,
            EventParticipationInvalidator participationInvalidator,
            Clock clock,
            EventLifecycleEvents lifecycleEvents,
            PlatformTransactionManager transactionManager,
            EventCancellationObservability observability,
            Optional<RedisEventCache> cache) {

        var service = new CancelEventService(eventRepository, participationInvalidator, clock, lifecycleEvents);

        var transactionTemplate = new TransactionTemplate(transactionManager);

        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);

        return command -> observability.observeCancellation(() -> transactionTemplate.executeWithoutResult(_ -> {
            service.execute(command);
            cache.ifPresent(redis -> redis.evictAfterCommit(command.eventId()));
        }));
    }
}
