package cn.edu.club.registration.domain;

import java.time.Instant;
import java.util.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;

/** 无数据库副作用的容量转正计划；调用方必须在全部必要锁后重读事实与服务器时间。 */
public final class CapacityPromotionPlan {
    private CapacityPromotionPlan() {}
    public record Promotion(long registrationId, long round, long versionBefore, long versionAfter,
                            ParticipationState fromState, ParticipationState toState,
                            long waitSequence, long operatorUserId, String executorType, String triggerSource) {}
    public static List<Promotion> create(int capacity, int occupied, boolean published, boolean closed,
            Instant deadline, Instant lockedNow, long trustedOperatorId, List<CurrentRegistration> candidates) {
        Objects.requireNonNull(deadline); Objects.requireNonNull(lockedNow); Objects.requireNonNull(candidates);
        if (capacity <= 0 || occupied < 0 || occupied > capacity || trustedOperatorId <= 0)
            throw new IllegalArgumentException("容量、占额或可信触发者无效");
        if (!published || !lockedNow.isBefore(deadline)) throw new IllegalStateException("锁后资格不允许容量递补");
        if (closed) return List.of();
        var ordered = candidates.stream().filter(c -> c.state() == ParticipationState.WAITLISTED)
            .sorted(Comparator.comparingLong(c -> c.waitOrder())).toList();
        var ids = new HashSet<Long>(); var sequences = new HashSet<Long>();
        for (var c : ordered) if (!ids.add(c.id()) || !sequences.add(c.waitOrder()))
            throw new IllegalArgumentException("候补身份或持久序号重复");
        return ordered.stream().limit(capacity - occupied).map(c -> new Promotion(c.id(), c.round(), c.version(),
            Math.addExact(c.version(), 1), ParticipationState.WAITLISTED, ParticipationState.PROMOTED,
            c.waitOrder(), trustedOperatorId, "SYSTEM", "CAPACITY_INCREASE")).toList();
    }
}
