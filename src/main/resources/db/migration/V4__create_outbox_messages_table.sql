CREATE TABLE outbox_messages
(
    id              UUID        PRIMARY KEY,
    event_id        UUID        NOT NULL,
    event_type      TEXT        NOT NULL,
    event_version   INTEGER     NOT NULL,
    outbox_sequence BIGINT      GENERATED ALWAYS AS IDENTITY,
    occurred_at     TIMESTAMPTZ NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payload         JSONB       NOT NULL,
    published_at    TIMESTAMPTZ,

    CONSTRAINT uq_outbox_messages_sequence
        UNIQUE (outbox_sequence),

    CONSTRAINT ck_outbox_messages_type_not_blank
        CHECK (event_type ~ '[^[:space:]]'),

    CONSTRAINT ck_outbox_messages_version_positive
        CHECK (event_version > 0),

    CONSTRAINT ck_outbox_messages_payload_object
        CHECK (jsonb_typeof(payload) = 'object')
);

CREATE INDEX idx_outbox_messages_pending_sequence
    ON outbox_messages (outbox_sequence)
    WHERE published_at IS NULL;
