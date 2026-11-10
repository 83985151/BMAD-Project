-- Preserve legacy minimal rows as unknown fields, without inventing history or publishing them.
ALTER TABLE club_event
    ADD COLUMN title VARCHAR(100) NULL,
    ADD COLUMN content TEXT NULL,
    ADD COLUMN location VARCHAR(200) NULL,
    ADD COLUMN starts_at DATETIME(3) NULL,
    ADD COLUMN created_at DATETIME(3) NULL,
    ADD KEY ix_club_event_club_created (club_id, event_id);
