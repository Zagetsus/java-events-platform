package io.github.zagetsus.events.notifications.infrastructure.adapter.out.persistence;

import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.out.NotificationRepository;
import io.github.zagetsus.events.notifications.domain.model.NotificationType;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class PostgresNotificationRepository implements NotificationRepository {
    private final JdbcClient jdbc;

    public PostgresNotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean claim(NotificationEvent event) {
        return jdbc.sql("""
                INSERT INTO notification_inbox (message_id, event_id, event_type, event_version, occurred_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (message_id) DO NOTHING
                """)
                        .param(event.messageId())
                        .param(event.eventId())
                        .param(event.type())
                        .param(event.version())
                        .param(event.occurredAt().atOffset(ZoneOffset.UTC))
                        .update()
                == 1;
    }

    @Override
    public void save(UUID messageId, UUID recipientId, NotificationType type) {
        jdbc.sql("""
                INSERT INTO notifications (message_id, recipient_id, notification_type)
                VALUES (?, ?, ?)
                """).param(messageId).param(recipientId).param(type.name()).update();
    }
}
