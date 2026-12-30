package io.github.zagetsus.events.notifications.infrastructure.adapter.in.kafka;

import io.github.zagetsus.events.notifications.application.port.in.NotificationEvent;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class NotificationEventDecoder {
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build();

    public NotificationEvent decode(String key, String value) {
        if (value == null) {
            throw new IllegalArgumentException("Missing message");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(value);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Malformed JSON", exception);
        }
        var id = uuid(root, "id");
        var eventId = uuid(root, "eventId");
        if (!eventId.toString().equals(key)) {
            throw new IllegalArgumentException("Mismatched event key");
        }
        var type = text(root, "type");
        if (integer(root, "version") != 1) {
            throw new IllegalArgumentException("Unsupported version");
        }
        var occurredAt = timestamp(root, "occurredAt");
        var payload = root.path("payload");
        if (!payload.isObject()) {
            throw new IllegalArgumentException("Missing payload object");
        }

        UUID organizer = null;
        UUID participant = null;
        switch (type) {
            case "event.created" -> {
                organizer = uuid(payload, "organizerId");
                text(payload, "title");
                timestamp(payload, "startsAt");
                if (integer(payload, "capacity") <= 0) {
                    throw new IllegalArgumentException("Invalid capacity");
                }
            }
            case "event.cancelled" -> organizer = uuid(payload, "organizerId");
            case "registration.confirmed", "registration.cancelled" -> {
                uuid(payload, "registrationId");
                participant = uuid(payload, "participantId");
            }
            case "waitlist.joined", "waitlist.withdrawn", "waitlist.promoted" -> {
                uuid(payload, "waitlistEntryId");
                participant = uuid(payload, "participantId");
                if ("waitlist.promoted".equals(type)) {
                    uuid(payload, "registrationId");
                }
            }
            default -> throw new IllegalArgumentException("Unsupported event type");
        }
        return new NotificationEvent(id, eventId, type, 1, occurredAt, organizer, participant);
    }

    private String text(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Invalid " + field);
        }
        return value.asString();
    }

    private int integer(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Invalid " + field);
        }
        return value.intValue();
    }

    private UUID uuid(JsonNode node, String field) {
        var value = text(node, field);
        UUID id;
        try {
            id = UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid " + field, exception);
        }
        if (!id.toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException("Invalid " + field);
        }
        return id;
    }

    private Instant timestamp(JsonNode node, String field) {
        try {
            return Instant.parse(text(node, field));
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Invalid " + field, exception);
        }
    }
}
