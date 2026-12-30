package io.github.zagetsus.events.infrastructure.integration.messaging;

import io.github.zagetsus.events.event.application.port.out.EventLifecycleEvents;
import io.github.zagetsus.events.event.domain.model.Event;
import io.github.zagetsus.events.messaging.application.model.IntegrationEvent;
import io.github.zagetsus.events.messaging.application.port.out.OutboxRepository;
import io.github.zagetsus.events.registration.application.port.out.RegistrationLifecycleEvents;
import io.github.zagetsus.events.registration.domain.model.Registration;
import io.github.zagetsus.events.waitlist.application.port.out.WaitlistLifecycleEvents;
import io.github.zagetsus.events.waitlist.domain.model.WaitlistEntry;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxLifecycleEventsAdapter
        implements EventLifecycleEvents, RegistrationLifecycleEvents, WaitlistLifecycleEvents {

    private final OutboxRepository outboxRepository;
    private final JsonMapper jsonMapper;

    public OutboxLifecycleEventsAdapter(OutboxRepository outboxRepository, JsonMapper jsonMapper) {

        this.outboxRepository = outboxRepository;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void eventCreated(Event event, Instant occurredAt) {
        append(
                event.getId(),
                "event.created",
                occurredAt,
                Map.of(
                        "organizerId", event.getOrganizerId(),
                        "title", event.getTitle(),
                        "startsAt", event.getStartsAt().toString(),
                        "capacity", event.getCapacity()));
    }

    @Override
    public void eventCancelled(Event event, Instant occurredAt) {
        append(event.getId(), "event.cancelled", occurredAt, Map.of("organizerId", event.getOrganizerId()));
    }

    @Override
    public void registrationConfirmed(Registration registration, Instant occurredAt) {

        append(registration.getEventId(), "registration.confirmed", occurredAt, registrationPayload(registration));
    }

    @Override
    public void registrationCancelled(Registration registration, Instant occurredAt) {

        append(registration.getEventId(), "registration.cancelled", occurredAt, registrationPayload(registration));
    }

    @Override
    public void waitlistPromoted(Registration registration, UUID waitlistEntryId, Instant occurredAt) {

        append(
                registration.getEventId(),
                "waitlist.promoted",
                occurredAt,
                Map.of(
                        "registrationId", registration.getId(),
                        "participantId", registration.getParticipantId(),
                        "waitlistEntryId", waitlistEntryId));
    }

    @Override
    public void waitlistJoined(WaitlistEntry entry, Instant occurredAt) {
        append(entry.eventId(), "waitlist.joined", occurredAt, waitlistPayload(entry));
    }

    @Override
    public void waitlistWithdrawn(WaitlistEntry entry, Instant occurredAt) {
        append(entry.eventId(), "waitlist.withdrawn", occurredAt, waitlistPayload(entry));
    }

    private Map<String, Object> registrationPayload(Registration registration) {
        return Map.of(
                "registrationId", registration.getId(),
                "participantId", registration.getParticipantId());
    }

    private Map<String, Object> waitlistPayload(WaitlistEntry entry) {
        return Map.of(
                "waitlistEntryId", entry.id(),
                "participantId", entry.participantId());
    }

    private void append(UUID eventId, String type, Instant occurredAt, Map<String, Object> payload) {

        var integrationEvent = new IntegrationEvent(
                UUID.randomUUID(), eventId, type, 1, occurredAt, jsonMapper.writeValueAsString(payload));

        outboxRepository.append(integrationEvent);
    }
}
