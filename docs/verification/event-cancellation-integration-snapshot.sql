-- Read-only observation for an isolated integration database.
-- Replace NULL with the actual positive event ID before executing.
-- SET changes only a connection-local variable; no persistent data is written.
-- Requires C V4 tables plus the allocated Story 2.8 V8 cancellation migration.
-- Run before/after with all relevant transactions finished; retain full ordered output.
SET @event_id = NULL;

SELECT DATABASE() AS observed_database, VERSION() AS mysql_version,
       @event_id AS observed_event_id;

SELECT version, description, script, checksum, success
FROM flyway_schema_history ORDER BY installed_rank;

SELECT * FROM club_event WHERE event_id = @event_id ORDER BY event_id;
SELECT * FROM registration_current WHERE event_id = @event_id
ORDER BY registration_id;
SELECT h.* FROM registration_history h
JOIN registration_current r ON r.registration_id = h.registration_id
WHERE r.event_id = @event_id ORDER BY h.history_id;
SELECT * FROM registration_request WHERE event_id = @event_id ORDER BY user_id, request_id;
SELECT * FROM registration_queue WHERE event_id = @event_id ORDER BY event_id;
SELECT * FROM event_cancellation_history WHERE event_id = @event_id ORDER BY cancellation_id;

-- Summary is supplementary; full rows above are required for rollback assertions.
SELECT state, COUNT(*) AS current_count FROM registration_current
WHERE event_id = @event_id GROUP BY state ORDER BY state;
SELECT COUNT(*) AS remaining_effective_promoted_waitlisted
FROM registration_current WHERE event_id = @event_id
AND state IN ('EFFECTIVE', 'PROMOTED', 'WAITLISTED');
SELECT COUNT(*) AS cancellation_audit_count FROM event_cancellation_history
WHERE event_id = @event_id;

-- Repeat the event-specific queries for a CONTROL event in a separate run.
-- Do not use a zero active-count alone as proof that all expected rows survived.
