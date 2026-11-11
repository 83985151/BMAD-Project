-- Append-only business history; application code only inserts, never overwrites a decision.
CREATE TABLE event_review_history (
    review_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL,
    reviewed_at DATETIME(3) NOT NULL,
    action VARCHAR(16) NOT NULL,
    opinion TEXT NOT NULL,
    snapshot LONGTEXT NOT NULL,
    CONSTRAINT fk_event_review_event FOREIGN KEY (event_id) REFERENCES club_event(event_id),
    CONSTRAINT fk_event_review_actor FOREIGN KEY (actor_user_id) REFERENCES app_user(user_id),
    CONSTRAINT ck_event_review_action CHECK (action IN ('APPROVE','REJECT')),
    KEY ix_event_review_event (event_id, review_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE club_event ADD KEY ix_club_event_lifecycle_id (lifecycle, event_id);
