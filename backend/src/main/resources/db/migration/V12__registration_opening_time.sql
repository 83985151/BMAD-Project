-- Existing activities retain their original immediate-opening behavior.
ALTER TABLE club_event ADD COLUMN registration_starts_at DATETIME(3) NULL;
