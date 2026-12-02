package cn.edu.club.registration.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** 内部判断结果，不是公共业务码，也不会执行报名写入或分配新轮次/序号。 */
public record RegistrationDecision(
        Kind kind,
        Set<Reason> reasons,
        Optional<RegistrationFacts.CurrentRegistration> currentResult) {

    public RegistrationDecision {
        Objects.requireNonNull(kind, "kind");
        reasons = Set.copyOf(reasons);
        Objects.requireNonNull(currentResult, "currentResult");
        if (kind == Kind.EXISTING && (currentResult.isEmpty() || !currentResult.get().participating())) {
            throw new IllegalArgumentException("合法重复必须携带当前参与结果");
        }
        if (kind == Kind.EVENT_CANCELLED && currentResult.filter(
                RegistrationFacts.CurrentRegistration::participating).isPresent()) {
            throw new IllegalArgumentException("活动取消不能展示有效参与");
        }
    }

    public enum Kind {
        CREATE_EFFECTIVE, CREATE_WAITLISTED, EXISTING, REJECTED, EVENT_CANCELLED, NEEDS_CONFIRMATION
    }

    public enum Reason { REQUEST_MISMATCH, REQUEST_EXPIRED, REGISTRATION_CLOSED, REGISTRATION_NOT_STARTED, DEADLINE_REACHED, EVENT_CANCELLED }
}
