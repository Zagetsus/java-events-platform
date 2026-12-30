package io.github.zagetsus.events.notifications;

import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.zagetsus.events.notifications.infrastructure.adapter.in.kafka.NotificationEventDecoder;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class NotificationEventDecoderTest {
    private final NotificationEventDecoder decoder = new NotificationEventDecoder();
    private final String key = UUID.randomUUID().toString();
    private final String valid = """
            {"id":"%s","eventId":"%s","type":"event.cancelled","version":1,
             "occurredAt":"2026-12-30T10:00:00Z","payload":{"organizerId":"%s"}}
            """.formatted(UUID.randomUUID(), key, UUID.randomUUID());

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"{", "null", "[]", "{}", "true", "{} {}"})
    void shouldRejectMalformedValues(String value) {
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, value));
    }

    @Test
    void shouldRejectInvalidTimestampsIdentifiersAndEncodedPayloads() {
        var invalidTime = valid.replace("2026-12-30T10:00:00Z", "yesterday");
        var invalidId = valid.replaceFirst("[0-9a-f-]{36}", "1-2-3-4-5");
        var encodedPayload = valid.substring(0, valid.indexOf("{\"organizerId")) + "\"{}\"}";
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, invalidTime));
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, invalidId));
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, encodedPayload));
    }

    @Test
    void shouldRequireMatchingKey() {
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(null, valid));
        assertThrows(
                IllegalArgumentException.class,
                () -> decoder.decode(UUID.randomUUID().toString(), valid));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "eventId", "type", "version", "occurredAt", "payload", "organizerId"})
    void shouldRequireFields(String field) {
        var missing = valid.replace("\"" + field + "\"", "\"missing\"");
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, missing));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "1.0", "\"1\"", "4294967297", "null"})
    void shouldRejectUnsupportedVersions(String version) {
        var message = valid.replace("\"version\":1", "\"version\":" + version);
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, message));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "event.other",
                "event.created",
                "registration.confirmed",
                "registration.cancelled",
                "waitlist.joined",
                "waitlist.withdrawn",
                "waitlist.promoted"
            })
    void shouldRejectUnknownTypeOrIncompletePayload(String type) {
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(key, valid.replace("event.cancelled", type)));
    }
}
