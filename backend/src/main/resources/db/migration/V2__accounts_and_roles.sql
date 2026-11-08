-- 仅建立登录必需结构和非秘密角色数据；开发账号通过独立工具初始化。
CREATE TABLE app_role (
    role_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (role_code)
) ENGINE=InnoDB;

INSERT INTO app_role (role_code) VALUES ('STUDENT'), ('CLUB_MANAGER'), ('ADMIN');

CREATE TABLE app_user (
    user_id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_ci NOT NULL,
    password_hash VARCHAR(60) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    account_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
    updated_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
    PRIMARY KEY (user_id),
    CONSTRAINT uq_app_user_username UNIQUE (username),
    CONSTRAINT fk_app_user_role FOREIGN KEY (role_code) REFERENCES app_role (role_code),
    CONSTRAINT ck_app_user_role_trimmed CHECK (CHAR_LENGTH(role_code) = CHAR_LENGTH(TRIM(role_code))),
    CONSTRAINT ck_app_user_username CHECK (CHAR_LENGTH(TRIM(username)) > 0 AND CHAR_LENGTH(username) = CHAR_LENGTH(TRIM(username))),
    CONSTRAINT ck_app_user_password_hash CHECK (CHAR_LENGTH(password_hash) = 60 AND LEFT(password_hash, 4) IN ('$2a$', '$2b$', '$2y$')),
    CONSTRAINT ck_app_user_status CHECK ((account_status = 'ACTIVE' AND CHAR_LENGTH(account_status) = 6) OR (account_status = 'DISABLED' AND CHAR_LENGTH(account_status) = 8))
) ENGINE=InnoDB;
