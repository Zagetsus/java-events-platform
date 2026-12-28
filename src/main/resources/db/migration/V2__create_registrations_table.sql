CREATE TABLE registrations (
                               id UUID PRIMARY KEY,
                               event_id UUID NOT NULL,
                               participant_id UUID NOT NULL,
                               registered_at TIMESTAMPTZ NOT NULL,
                               status TEXT NOT NULL,

                               CONSTRAINT fk_registrations_event
                                   FOREIGN KEY (event_id) REFERENCES events (id),

                               CONSTRAINT chk_registrations_status
                                   CHECK (status IN ('CONFIRMED', 'CANCELLED'))
);

CREATE UNIQUE INDEX uq_registrations_event_participant_confirmed
    ON registrations (event_id, participant_id)
    WHERE status = 'CONFIRMED';