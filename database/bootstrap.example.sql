-- Execute as a MySQL administrator after replacing the local password.
-- Development-only user for the local loopback address; never use production credentials.
CREATE DATABASE IF NOT EXISTS club_events CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'club_dev'@'127.0.0.1' IDENTIFIED BY 'REPLACE_WITH_LOCAL_PASSWORD';
GRANT ALL PRIVILEGES ON club_events.* TO 'club_dev'@'127.0.0.1';
-- Domain schema migrations belong to backend/src/main/resources/db/migration.
