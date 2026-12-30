package io.github.zagetsus.events.notifications.infrastructure.config;

import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
import io.github.zagetsus.events.notifications.application.port.out.NotificationRepository;
import io.github.zagetsus.events.notifications.application.usecase.ProcessNotificationService;
import io.github.zagetsus.events.notifications.infrastructure.observability.NotificationAttempt;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class NotificationConfiguration {
    @Bean
    ProcessNotificationUseCase processNotification(
            NotificationRepository repository, PlatformTransactionManager manager, MeterRegistry registry) {
        var service = new ProcessNotificationService(repository);
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return event -> {
            var attempt = new NotificationAttempt(registry, event);
            try {
                return transaction.execute(_ -> {
                    TransactionSynchronizationManager.registerSynchronization(attempt);
                    var outcome = service.process(event);
                    attempt.processed(outcome);
                    return outcome;
                });
            } catch (RuntimeException failure) {
                // Includes failure to begin a transaction, before synchronization is registered.
                attempt.failed();
                throw failure;
            }
        };
    }
}
