ALTER TABLE outbox_messages
    ADD COLUMN attempt_count BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN last_attempt_at TIMESTAMPTZ,
    ADD COLUMN next_attempt_at TIMESTAMPTZ,
    ADD COLUMN last_error VARCHAR(512),
    ADD CONSTRAINT ck_outbox_attempts CHECK (
        (attempt_count = 0 AND last_attempt_at IS NULL) OR
        (attempt_count > 0 AND last_attempt_at IS NOT NULL)
    ),
    ADD CONSTRAINT ck_outbox_retry CHECK (
        (next_attempt_at IS NULL AND last_error IS NULL) OR
        (published_at IS NULL AND attempt_count > 0 AND next_attempt_at IS NOT NULL
            AND next_attempt_at >= last_attempt_at AND last_error IS NOT NULL)
    );

CREATE INDEX idx_outbox_pending_event_sequence
    ON outbox_messages (event_id, outbox_sequence)
    WHERE published_at IS NULL;
