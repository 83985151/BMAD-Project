package cn.edu.club.event;

import java.time.Instant;

/** 内部事务快照，不直接作为前端响应；快照不是锁所有权凭据。 */
public record LockedEvent(
        Long eventId, Long clubId, EventLifecycle lifecycle,
        boolean registrationClosed, Instant deadline, int capacity,
        String publicCancellationReason, Instant registrationStartsAt) {
    public LockedEvent(Long eventId, Long clubId, EventLifecycle lifecycle, boolean registrationClosed,
                       Instant deadline, int capacity, String publicCancellationReason) {
        this(eventId, clubId, lifecycle, registrationClosed, deadline, capacity, publicCancellationReason, null);
    }
}
