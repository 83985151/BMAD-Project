-- V8 formally allocated to Story 2.8 by A, confirmed 2026-11-13.
-- V1-V7 remain immutable. Append-only cancellation audit; no recovery operation.
-- Preserve pre-V8 CANCELLED records without fabricated audit backfill.
-- Do not modify registration current/history/request/queue data in this migration.
-- V3 had a 500-character limit; the approved cancellation input allows 1000 Unicode code points.
ALTER TABLE club_event MODIFY COLUMN public_cancellation_reason VARCHAR(1000) NULL;

CREATE TABLE event_cancellation_history (
    cancellation_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL,
    cancelled_at DATETIME(3) NOT NULL,
    action VARCHAR(16) NOT NULL,
    public_reason TEXT NOT NULL,
    snapshot LONGTEXT NOT NULL,
    CONSTRAINT fk_event_cancel_event FOREIGN KEY (event_id) REFERENCES club_event(event_id),
    CONSTRAINT fk_event_cancel_actor FOREIGN KEY (actor_user_id) REFERENCES app_user(user_id),
    CONSTRAINT ck_event_cancel_action CHECK (action='CANCEL'),
    CONSTRAINT ck_event_cancel_reason CHECK (CHAR_LENGTH(public_reason) BETWEEN 1 AND 1000),
    UNIQUE KEY uk_event_cancel_event (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
