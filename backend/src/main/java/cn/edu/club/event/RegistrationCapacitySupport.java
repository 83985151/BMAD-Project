package cn.edu.club.event;

import java.time.Instant;

/**
 * B-side LOCAL CANDIDATE contract, pending C review. No production adapter is supplied.
 * Both operations MUST join the caller's non-read-only READ_COMMITTED transaction on
 * the event datasource, after the shared event row lock. Never use REQUIRES_NEW,
 * async work or independent connections. C owns registration state and history.
 * occupied includes EFFECTIVE and PROMOTED; promotion reads the latest event capacity,
 * respects C's persistent queue order, and returns the actual number promoted.
 * An adapter must propagate failures so the entire caller transaction rolls back.
 */
public interface RegistrationCapacitySupport {
    int occupied(long eventId);
    int promoteWaitlisted(long eventId, Instant decisionTime);
}
