package io.github.zagetsus.events.event.infrastructure.config;

import io.github.zagetsus.events.event.application.port.in.CreateEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventRepository;
import io.github.zagetsus.events.event.application.usecase.CreateEventService;
import io.github.zagetsus.events.event.application.port.in.GetEventUseCase;
import io.github.zagetsus.events.event.application.port.out.EventQueryRepository;
import io.github.zagetsus.events.event.application.usecase.GetEventService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class EventConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public CreateEventUseCase createEventUseCase(
            EventRepository eventRepository,
            Clock clock
    ) {
        return new CreateEventService(eventRepository, clock);
    }

    @Bean
    public GetEventUseCase getEventUseCase(
            EventQueryRepository eventQueryRepository
    ) {
        return new GetEventService(eventQueryRepository);
    }
}