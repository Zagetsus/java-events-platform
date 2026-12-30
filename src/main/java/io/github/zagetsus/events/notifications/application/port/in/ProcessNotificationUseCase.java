package io.github.zagetsus.events.notifications.application.port.in;

public interface ProcessNotificationUseCase {
    void process(NotificationEvent event);
}
