package cn.edu.club.event;

import java.time.Instant;
import org.springframework.transaction.annotation.*;

/** C-owned implementation must use the caller's connection and activity-first lock order.
 * No implementation is installed by B. REQUIRES_NEW, async work and no-op adapters are forbidden.
 * Invalidate EFFECTIVE/PROMOTED/WAITLISTED, append history, preserve student cancellations;
 * never promote a waiter. Any failure must propagate and roll back the complete cancellation.
 */
public interface EventCancellationRegistrationPort {
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    void invalidate(long eventId, long actorUserId, Instant cancelledAt, String publicReason);
}
