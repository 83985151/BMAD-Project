-- V3 的 club_id 曾只校验正数，不能把旧活动静默交给新生成的同号社团。
-- 若此检查失败，先核实旧活动归属；禁止猜测或伪造社团映射。
CREATE TABLE club_migration_guard (
    event_count BIGINT NOT NULL,
    CONSTRAINT ck_no_unmapped_club_events CHECK (event_count=0)
) ENGINE=InnoDB;
INSERT INTO club_migration_guard(event_count) SELECT COUNT(*) FROM club_event;
DROP TABLE club_migration_guard;

CREATE TABLE club (
    club_id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_ci NOT NULL,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
    updated_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
    PRIMARY KEY (club_id),
    CONSTRAINT uq_club_name UNIQUE (name),
    CONSTRAINT ck_club_name CHECK (CHAR_LENGTH(name) BETWEEN 1 AND 100 AND CHAR_LENGTH(name)=CHAR_LENGTH(TRIM(name)) AND NOT REGEXP_LIKE(name, '^[[:space:]]|[[:space:]]$')),
    CONSTRAINT ck_club_status CHECK ((status='ACTIVE' AND CHAR_LENGTH(status)=6) OR (status='DISABLED' AND CHAR_LENGTH(status)=8))
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE club_organizer (
    user_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    PRIMARY KEY (user_id),
    KEY ix_club_organizer_club (club_id),
    CONSTRAINT fk_club_organizer_user FOREIGN KEY (user_id) REFERENCES app_user(user_id),
    CONSTRAINT fk_club_organizer_club FOREIGN KEY (club_id) REFERENCES club(club_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

ALTER TABLE club_event ADD CONSTRAINT fk_club_event_club
    FOREIGN KEY (club_id) REFERENCES club(club_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
