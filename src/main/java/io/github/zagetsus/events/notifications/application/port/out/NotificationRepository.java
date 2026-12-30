package io.github.zagetsus.events.notifications.application.port.out;

import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.domain.model.NotificationType;
import java.util.UUID;

public interface NotificationRepository {
    boolean claim(NotificationEvent event);

    void save(UUID messageId, UUID recipientId, NotificationType type);
}
