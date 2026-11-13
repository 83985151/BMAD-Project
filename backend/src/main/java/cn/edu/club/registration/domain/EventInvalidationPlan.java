package cn.edu.club.registration.domain;

import java.util.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;

/** 无副作用的活动取消目标选择；不决定尚待确认的版本和历史审计协议。 */
public final class EventInvalidationPlan {
    private EventInvalidationPlan() {}
    public record Target(long registrationId,long round,long versionBefore,ParticipationState fromState,
                         ParticipationState toState) {}
    public static List<Target> select(List<CurrentRegistration> current) {
        Objects.requireNonNull(current);
        var identities=new HashSet<Long>();
        for(var c:current) if(!identities.add(c.id())) throw new IllegalArgumentException("当前报名身份重复");
        return current.stream().filter(CurrentRegistration::participating)
            .sorted(Comparator.comparingLong(CurrentRegistration::id))
            .map(c->new Target(c.id(),c.round(),c.version(),c.state(),ParticipationState.EVENT_INVALIDATED)).toList();
    }
}
