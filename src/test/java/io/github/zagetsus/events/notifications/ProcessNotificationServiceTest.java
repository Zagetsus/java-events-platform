package io.github.zagetsus.events.notifications;

import static org.mockito.Mockito.*;

import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import io.github.zagetsus.events.notifications.application.port.out.NotificationRepository;
import io.github.zagetsus.events.notifications.application.usecase.ProcessNotificationService;
import io.github.zagetsus.events.notifications.domain.model.NotificationType;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProcessNotificationServiceTest {
    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final ProcessNotificationService service = new ProcessNotificationService(repository);
    private final UUID organizer = UUID.randomUUID();
    private final UUID participant = UUID.randomUUID();

    @ParameterizedTest
    @CsvSource({
        "event.cancelled,EVENT_CANCELLED",
        "registration.confirmed,REGISTRATION_CONFIRMED",
        "registration.cancelled,REGISTRATION_CANCELLED",
        "waitlist.joined,WAITLIST_JOINED",
        "waitlist.withdrawn,WAITLIST_WITHDRAWN",
        "waitlist.promoted,WAITLIST_PROMOTED"
    })
    void shouldPersistOnlyTheIntendedRecipient(String type, NotificationType expected) {
        var event = event(type);
        when(repository.claim(event)).thenReturn(true, false);

        service.process(event);
        service.process(event);

        var recipient = type.equals("event.cancelled") ? organizer : participant;
        verify(repository, times(2)).claim(event);
        verify(repository).save(event.messageId(), recipient, expected);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void shouldClaimCreationWithoutSavingNotification() {
        var event = event("event.created");
        when(repository.claim(event)).thenReturn(true);
        service.process(event);
        verify(repository).claim(event);
        verifyNoMoreInteractions(repository);
    }

    private NotificationEvent event(String type) {
        return new NotificationEvent(
                UUID.randomUUID(), UUID.randomUUID(), type, 1, Instant.EPOCH, organizer, participant);
    }
}
