CREATE TABLE notification_inbox
(
    message_id    UUID PRIMARY KEY,
    event_id      UUID NOT NULL,
    event_type    TEXT NOT NULL,
    event_version INTEGER NOT NULL CHECK (event_version > 0),
    occurred_at   TIMESTAMPTZ NOT NULL,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE notifications
(
    message_id        UUID PRIMARY KEY REFERENCES notification_inbox (message_id),
    recipient_id      UUID NOT NULL,
    notification_type TEXT NOT NULL CHECK (notification_type IN (
        'EVENT_CANCELLED', 'REGISTRATION_CONFIRMED', 'REGISTRATION_CANCELLED',
        'WAITLIST_JOINED', 'WAITLIST_WITHDRAWN', 'WAITLIST_PROMOTED'
    )),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
