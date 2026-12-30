package io.github.zagetsus.events.notifications.application.port.in;

public interface ProcessNotificationUseCase {
    enum Outcome {
        CREATED,
        DUPLICATE,
        IGNORED
    }

    Outcome process(NotificationEvent event);
}
