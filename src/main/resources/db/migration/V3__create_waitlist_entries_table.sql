CREATE TABLE waitlist_entries (
                                  id UUID PRIMARY KEY,
                                  event_id UUID NOT NULL,
                                  participant_id UUID NOT NULL,
                                  queue_sequence BIGINT GENERATED ALWAYS AS IDENTITY,
                                  joined_at TIMESTAMPTZ NOT NULL,
                                  status TEXT NOT NULL,

                                  CONSTRAINT fk_waitlist_entries_event
                                      FOREIGN KEY (event_id) REFERENCES events (id),

                                  CONSTRAINT uq_waitlist_entries_queue_sequence
                                      UNIQUE (queue_sequence),

                                  CONSTRAINT chk_waitlist_entries_status
                                      CHECK (status IN (
                                                        'WAITING',
                                                        'PROMOTED',
                                                        'WITHDRAWN',
                                                        'INVALIDATED'
                                          ))
);

CREATE UNIQUE INDEX uq_waitlist_entries_event_participant_waiting
    ON waitlist_entries (event_id, participant_id)
    WHERE status = 'WAITING';

CREATE INDEX idx_waitlist_entries_event_fifo
    ON waitlist_entries (event_id, queue_sequence)
    WHERE status = 'WAITING';