package io.github.zagetsus.events.notifications.application.usecase;

import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.in.ProcessNotificationUseCase;
import io.github.zagetsus.events.notifications.application.port.out.NotificationRepository;
import io.github.zagetsus.events.notifications.domain.model.NotificationType;

public record ProcessNotificationService(NotificationRepository repository) implements ProcessNotificationUseCase {
    @Override
    public Outcome process(NotificationEvent event) {
        if (!repository.claim(event)) {
            return Outcome.DUPLICATE;
        }
        if ("event.created".equals(event.type())) {
            return Outcome.IGNORED;
        }

        var type = switch (event.type()) {
            case "event.cancelled" -> NotificationType.EVENT_CANCELLED;
            case "registration.confirmed" -> NotificationType.REGISTRATION_CONFIRMED;
            case "registration.cancelled" -> NotificationType.REGISTRATION_CANCELLED;
            case "waitlist.joined" -> NotificationType.WAITLIST_JOINED;
            case "waitlist.withdrawn" -> NotificationType.WAITLIST_WITHDRAWN;
            case "waitlist.promoted" -> NotificationType.WAITLIST_PROMOTED;
            default -> throw new IllegalArgumentException("Unsupported notification event");
        };
        var recipient = type == NotificationType.EVENT_CANCELLED ? event.organizerId() : event.participantId();
        repository.save(event.messageId(), recipient, type);
        return Outcome.CREATED;
    }
}
