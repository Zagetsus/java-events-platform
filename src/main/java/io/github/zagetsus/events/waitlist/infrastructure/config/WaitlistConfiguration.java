package io.github.zagetsus.events.waitlist.infrastructure.config;

import io.github.zagetsus.events.waitlist.application.port.in.JoinWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.in.WithdrawWaitlistUseCase;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistLifecycleEvents;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistParticipationRepository;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistRepository;
import io.github.zagetsus.events.waitlist.application.usecase.JoinWaitlistService;
import io.github.zagetsus.events.waitlist.application.usecase.WithdrawWaitlistService;
import io.github.zagetsus.events.waitlist.infrastructure.observability.WaitlistObservability;
import java.time.Clock;
import java.util.Objects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class WaitlistConfiguration {

    @Bean
    JoinWaitlistUseCase joinWaitlistUseCase(
            WaitlistParticipationRepository participationRepository,
            WaitlistRepository waitlistRepository,
            Clock clock,
            WaitlistLifecycleEvents lifecycleEvents,
            PlatformTransactionManager transactionManager,
            WaitlistObservability observability) {

        var service = new JoinWaitlistService(participationRepository, waitlistRepository, clock, lifecycleEvents);

        var transactionTemplate = createTransactionTemplate(transactionManager);

        return command -> observability.observeJoin(
                () -> Objects.requireNonNull(transactionTemplate.execute(_ -> service.execute(command))));
    }

    @Bean
    WithdrawWaitlistUseCase withdrawWaitlistUseCase(
            WaitlistParticipationRepository participationRepository,
            WaitlistRepository waitlistRepository,
            Clock clock,
            WaitlistLifecycleEvents lifecycleEvents,
            PlatformTransactionManager transactionManager,
            WaitlistObservability observability) {

        var service = new WithdrawWaitlistService(participationRepository, waitlistRepository, clock, lifecycleEvents);

        var transactionTemplate = createTransactionTemplate(transactionManager);

        return command -> observability.observeWithdrawal(
                () -> transactionTemplate.executeWithoutResult(_ -> service.execute(command)));
    }

    private TransactionTemplate createTransactionTemplate(PlatformTransactionManager transactionManager) {

        var transactionTemplate = new TransactionTemplate(transactionManager);

        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);

        return transactionTemplate;
    }
}
