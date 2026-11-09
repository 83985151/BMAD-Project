-- 已接受活动锁快照的最小持久化结构；完整活动创建/审核和社团归属另行实现。
-- 不改已执行的V1/V2，不预建报名或社团表，不插入开发活动。
CREATE TABLE club_event (
    event_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    lifecycle VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    registration_closed BOOLEAN NOT NULL DEFAULT FALSE,
    deadline DATETIME(3) NOT NULL,
    capacity INT NOT NULL,
    public_cancellation_reason VARCHAR(500) NULL,
    PRIMARY KEY (event_id),
    CONSTRAINT ck_club_event_club CHECK (club_id > 0),
    CONSTRAINT ck_club_event_lifecycle CHECK (CHAR_LENGTH(TRIM(lifecycle)) > 0 AND CHAR_LENGTH(lifecycle) = CHAR_LENGTH(TRIM(lifecycle))),
    CONSTRAINT ck_club_event_closed CHECK (registration_closed IN (0, 1)),
    CONSTRAINT ck_club_event_capacity CHECK (capacity > 0)
) ENGINE=InnoDB;
