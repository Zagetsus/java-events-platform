package io.github.zagetsus.events.registration.infrastructure.config;

import io.github.zagetsus.events.registration.application.port.in.CancelRegistrationUseCase;
import io.github.zagetsus.events.registration.application.port.in.RegisterParticipantUseCase;
import io.github.zagetsus.events.registration.application.port.out.RegistrationEventRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationRepository;
import io.github.zagetsus.events.registration.application.usecase.CancelRegistrationService;
import io.github.zagetsus.events.registration.application.usecase.RegisterParticipantService;
import io.github.zagetsus.events.registration.infrastructure.observability.RegistrationObservability;
import java.time.Clock;
import java.util.Objects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class RegistrationConfiguration {

    @Bean
    RegisterParticipantUseCase registerParticipantUseCase(
            RegistrationEventRepository eventRepository,
            RegistrationRepository registrationRepository,
            Clock clock,
            PlatformTransactionManager transactionManager,
            RegistrationObservability observability) {
        var service = new RegisterParticipantService(eventRepository, registrationRepository, clock);

        var transactionTemplate = new TransactionTemplate(transactionManager);

        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);

        return command -> observability.observeRegistration(
                () -> Objects.requireNonNull(transactionTemplate.execute(_ -> service.execute(command))));
    }

    @Bean
    public CancelRegistrationUseCase cancelRegistrationUseCase(
            RegistrationEventRepository eventRepository,
            RegistrationRepository registrationRepository,
            Clock clock,
            PlatformTransactionManager transactionManager,
            RegistrationObservability observability) {
        var service = new CancelRegistrationService(eventRepository, registrationRepository, clock);

        var transactionTemplate = new TransactionTemplate(transactionManager);

        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        return command -> observability.observeCancellation(
                () -> transactionTemplate.executeWithoutResult(_ -> service.execute(command)));
    }
}
