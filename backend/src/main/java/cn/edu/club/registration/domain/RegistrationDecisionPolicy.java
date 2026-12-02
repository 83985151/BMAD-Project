package cn.edu.club.registration.domain;

import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static cn.edu.club.registration.domain.RegistrationDecision.Kind.*;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.DEADLINE_REACHED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REGISTRATION_CLOSED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REGISTRATION_NOT_STARTED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REQUEST_EXPIRED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REQUEST_MISMATCH;
import static cn.edu.club.registration.domain.RegistrationFacts.ExpectedState.ABSENT;
import static cn.edu.club.registration.domain.RegistrationFacts.ParticipationState.*;

/**
 * 固定契约 017a7ce 的纯决策，不实现认证、锁、事务、持久化或 HTTP。
 * 新建决策仅表明可进入后续事务写入；不会恢复旧队列键或生成轮次。
 */
public final class RegistrationDecisionPolicy {

    public RegistrationDecision decide(RegistrationFacts facts) {
        Objects.requireNonNull(facts, "facts");
        var request = facts.request();
        var matched = facts.matchingRequest();

        // 已保存标识不能绑定另一次意图；复合限制的错误优先级尚未确认。
        if (matched.isPresent() && !matched.get().preconditions().equals(request.preconditions())) {
            var reasons = restrictions(facts);
            reasons.add(REQUEST_MISMATCH);
            if (facts.activity().cancelled()) {
                reasons.add(RegistrationDecision.Reason.EVENT_CANCELLED);
            }
            return rejection(reasons);
        }

        // 活动取消覆盖旧成功和普通旧轮次展示，不回放关联中的旧状态。
        if (facts.activity().cancelled()) {
            var result = facts.current().map(current -> current.participating()
                    ? new RegistrationFacts.CurrentRegistration(current.id(), current.round(), current.version(),
                        EVENT_INVALIDATED, current.registeredAt(), current.waitOrder())
                    : current);
            // 上述仅为失效展示投影，不代表执行了取消事务或递增持久版本。
            return new RegistrationDecision(EVENT_CANCELLED, Set.of(
                    RegistrationDecision.Reason.EVENT_CANCELLED), result);
        }

        if (matched.isPresent()) {
            var current = facts.current().orElseThrow();
            if (matched.get().round() == current.round() && current.participating()) {
                return existing(current);
            }
            return rejection(EnumSet.of(REQUEST_EXPIRED));
        }

        if (facts.current().isPresent()) {
            var current = facts.current().get();
            var origin = facts.currentCreation().orElseThrow();
            if (current.participating() && origin.preconditions().equals(request.preconditions())) {
                return existing(current);
            }
            boolean reapply = current.state() == CANCELLED
                    && request.preconditions().state() == RegistrationFacts.ExpectedState.CANCELLED
                    && request.preconditions().round() == current.round()
                    && request.preconditions().version() == current.version();
            if (!reapply) {
                var reasons = restrictions(facts);
                reasons.add(REQUEST_EXPIRED);
                return rejection(reasons);
            }
        } else if (request.preconditions().state() != ABSENT) {
            var reasons = restrictions(facts);
            reasons.add(REQUEST_EXPIRED);
            return rejection(reasons);
        }

        var restrictions = restrictions(facts);
        if (!restrictions.isEmpty()) {
            return rejection(restrictions);
        }
        var kind = facts.activity().occupied() < facts.activity().capacity() ? CREATE_EFFECTIVE : CREATE_WAITLISTED;
        return new RegistrationDecision(kind, Set.of(), Optional.empty());
    }

    private RegistrationDecision existing(RegistrationFacts.CurrentRegistration current) {
        return new RegistrationDecision(EXISTING, Set.of(), Optional.of(current));
    }

    private RegistrationDecision rejection(EnumSet<RegistrationDecision.Reason> reasons) {
        return new RegistrationDecision(reasons.size() > 1 ? NEEDS_CONFIRMATION : REJECTED,
                reasons, Optional.empty());
    }

    private EnumSet<RegistrationDecision.Reason> restrictions(RegistrationFacts facts) {
        var reasons = EnumSet.noneOf(RegistrationDecision.Reason.class);
        if (facts.activity().closed()) {
            reasons.add(REGISTRATION_CLOSED);
        }
        if (facts.activity().registrationStartsAt() != null && facts.now().truncatedTo(ChronoUnit.MILLIS)
                .isBefore(facts.activity().registrationStartsAt().truncatedTo(ChronoUnit.MILLIS))) {
            reasons.add(REGISTRATION_NOT_STARTED);
        }
        if (!facts.now().truncatedTo(ChronoUnit.MILLIS)
                .isBefore(facts.activity().deadline().truncatedTo(ChronoUnit.MILLIS))) {
            reasons.add(DEADLINE_REACHED);
        }
        return reasons;
    }
}
