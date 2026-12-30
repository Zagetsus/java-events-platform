package io.github.zagetsus.events.notifications.infrastructure.config;

import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
import io.github.zagetsus.events.notifications.application.port.out.NotificationRepository;
import io.github.zagetsus.events.notifications.application.usecase.ProcessNotificationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class NotificationConfiguration {
    @Bean
    ProcessNotificationUseCase processNotification(
            NotificationRepository repository, PlatformTransactionManager manager) {
        var service = new ProcessNotificationService(repository);
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return event -> transaction.executeWithoutResult(_ -> service.process(event));
    }
}
