ALTER TABLE events
    ADD CONSTRAINT ck_events_title_length
    CHECK (char_length(title) <= 255);
