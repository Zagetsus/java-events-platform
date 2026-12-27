CREATE TABLE events
(
    id           UUID         PRIMARY KEY,
    organizer_id UUID         NOT NULL,
    title        TEXT         NOT NULL,
    starts_at    TIMESTAMPTZ  NOT NULL,
    capacity     INTEGER      NOT NULL,
    status       VARCHAR(16)  NOT NULL,

    CONSTRAINT ck_events_title_not_blank
        CHECK (title ~ '[^[:space:]]'),

    CONSTRAINT ck_events_capacity_positive
        CHECK (capacity > 0),

    CONSTRAINT ck_events_status
        CHECK (status IN ('OPEN', 'CANCELLED', 'COMPLETED'))
);