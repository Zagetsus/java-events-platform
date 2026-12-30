package io.github.zagetsus.events.infrastructure.integration.messaging;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.zagetsus.events.event.application.port.out.EventLifecycleEvents;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.OutboxRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.domain.model.Registration;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistLifecycleEvents;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxLifecycleEventsAdapter
        implements EventLifecycleEvents, RegistrationLifecycleEvents, WaitlistLifecycleEvents {

    // Keep HTTP mapper customizations independent of persisted contracts.
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final OutboxRepository outboxRepository;

    public OutboxLifecycleEventsAdapter(OutboxRepository outboxRepository) {
        this.outboxRepository = outboxRepository;
    }

    @Override
    public void eventCreated(Event event, Instant occurredAt) {
        append(
                event.getId(),
                Contract.EVENT_CREATED,
                occurredAt,
                new EventCreated(
                        event.getOrganizerId(),
                        event.getTitle(),
                        event.getStartsAt().toString(),
                        event.getCapacity()));
    }

    @Override
    public void eventCancelled(Event event, Instant occurredAt) {
        append(event.getId(), Contract.EVENT_CANCELLED, occurredAt, new EventCancelled(event.getOrganizerId()));
    }

    @Override
    public void registrationConfirmed(Registration registration, Instant occurredAt) {
        append(
                registration.getEventId(),
                Contract.REGISTRATION_CONFIRMED,
                occurredAt,
                new RegistrationConfirmed(registration.getId(), registration.getParticipantId()));
    }

    @Override
    public void registrationCancelled(Registration registration, Instant occurredAt) {
        append(
                registration.getEventId(),
                Contract.REGISTRATION_CANCELLED,
                occurredAt,
                new RegistrationCancelled(registration.getId(), registration.getParticipantId()));
    }

    @Override
    public void waitlistPromoted(Registration registration, UUID waitlistEntryId, Instant occurredAt) {
        append(
                registration.getEventId(),
                Contract.WAITLIST_PROMOTED,
                occurredAt,
                new WaitlistPromoted(registration.getId(), registration.getParticipantId(), waitlistEntryId));
    }

    @Override
    public void waitlistJoined(WaitlistEntry entry, Instant occurredAt) {
        append(
                entry.eventId(),
                Contract.WAITLIST_JOINED,
                occurredAt,
                new WaitlistJoined(entry.id(), entry.participantId()));
    }

    @Override
    public void waitlistWithdrawn(WaitlistEntry entry, Instant occurredAt) {
        append(
                entry.eventId(),
                Contract.WAITLIST_WITHDRAWN,
                occurredAt,
                new WaitlistWithdrawn(entry.id(), entry.participantId()));
    }

    private void append(UUID eventId, Contract contract, Instant occurredAt, Record payload) {
        outboxRepository.append(new IntegrationEvent(
                UUID.randomUUID(),
                eventId,
                contract.type,
                contract.version,
                occurredAt,
                MAPPER.writeValueAsString(payload)));
    }

    private enum Contract {
        EVENT_CREATED("event.created", 1),
        EVENT_CANCELLED("event.cancelled", 1),
        REGISTRATION_CONFIRMED("registration.confirmed", 1),
        REGISTRATION_CANCELLED("registration.cancelled", 1),
        WAITLIST_JOINED("waitlist.joined", 1),
        WAITLIST_WITHDRAWN("waitlist.withdrawn", 1),
        WAITLIST_PROMOTED("waitlist.promoted", 1);

        private final String type;
        private final int version;

        Contract(String type, int version) {
            this.type = type;
            this.version = version;
        }
    }

    private record EventCreated(
            @JsonProperty("organizerId") UUID organizerId,
            @JsonProperty("title") String title,
            @JsonProperty("startsAt") String startsAt,
            @JsonProperty("capacity") int capacity) {}

    private record EventCancelled(
            @JsonProperty("organizerId") UUID organizerId) {}

    private record RegistrationConfirmed(
            @JsonProperty("registrationId") UUID registrationId,
            @JsonProperty("participantId") UUID participantId) {}

    private record RegistrationCancelled(
            @JsonProperty("registrationId") UUID registrationId,
            @JsonProperty("participantId") UUID participantId) {}

    private record WaitlistJoined(
            @JsonProperty("waitlistEntryId") UUID waitlistEntryId,
            @JsonProperty("participantId") UUID participantId) {}

    private record WaitlistWithdrawn(
            @JsonProperty("waitlistEntryId") UUID waitlistEntryId,
            @JsonProperty("participantId") UUID participantId) {}

    private record WaitlistPromoted(
            @JsonProperty("registrationId") UUID registrationId,
            @JsonProperty("participantId") UUID participantId,
            @JsonProperty("waitlistEntryId") UUID waitlistEntryId) {}
}
