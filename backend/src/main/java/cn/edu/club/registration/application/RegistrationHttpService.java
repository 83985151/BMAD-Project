package cn.edu.club.registration.application;

import cn.edu.club.registration.domain.RegistrationDecision;
import cn.edu.club.registration.domain.RegistrationFacts.Request;
import cn.edu.club.registration.persistence.RegistrationViewRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** HTTP用例事务：内部写服务加入本事务，首次读投影完成后才允许外层提交。 */
@Service
public class RegistrationHttpService {
    private final RegistrationWriteService writes;
    private final RegistrationViewRepository views;
    public RegistrationHttpService(RegistrationWriteService writes, RegistrationViewRepository views) {
        this.writes = writes; this.views = views;
    }
    public record Reply(int status, String code, RegistrationView data, List<String> conflicts) {
        static Reply of(int status, String code, RegistrationView data) { return new Reply(status, code, data, List.of()); }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Reply register(long trustedUserId, long eventId, Request request) {
        var result = writes.register(new RegistrationWriteService.Command(trustedUserId, eventId, request));
        return switch (result.outcome()) {
            case CREATED -> {
                var kind = result.decision().orElseThrow().kind();
                if (kind != RegistrationDecision.Kind.CREATE_EFFECTIVE && kind != RegistrationDecision.Kind.CREATE_WAITLISTED)
                    throw new IllegalStateException("创建结果与决策不一致");
                yield Reply.of(201, "REGISTRATION_CREATED", requiredView(trustedUserId, eventId));
            }
            case OUTSIDE_FIRST_SLICE -> Reply.of(409, "REGISTRATION_ACTION_UNSUPPORTED", null);
            case DECISION_ONLY -> {
                var decision = result.decision().orElseThrow();
                yield switch (decision.kind()) {
                    case EXISTING -> Reply.of(200, "REGISTRATION_EXISTS", requiredView(trustedUserId, eventId));
                    case EVENT_CANCELLED -> Reply.of(409, "EVENT_CANCELLED",
                        result.current().isPresent() ? requiredView(trustedUserId, eventId) : null);
                    case REJECTED -> {
                        var codes = publicConflicts(decision);
                        if (codes.size() != 1) throw new IllegalStateException("拒绝缺少唯一业务原因");
                        yield Reply.of(409, codes.get(0), null);
                    }
                    case NEEDS_CONFIRMATION -> new Reply(409, "REGISTRATION_CONFLICT", null, publicConflicts(decision));
                    default -> throw new IllegalStateException("仅有创建意图不能作为已写入成功");
                };
            }
        };
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public Reply current(long trustedUserId, long eventId) {
        return views.find(trustedUserId, eventId)
            .map(v -> Reply.of(200, "REGISTRATION_CURRENT", v))
            .orElseGet(() -> Reply.of(200, "REGISTRATION_ABSENT", null));
    }
    private RegistrationView requiredView(long userId, long eventId) {
        return views.find(userId, eventId).orElseThrow(() -> new IllegalStateException("当前结果投影缺失"));
    }
    private static List<String> publicConflicts(RegistrationDecision decision) {
        // 公开业务码显式映射，不序列化内部decision或依赖Set迭代顺序。
        return List.of(RegistrationDecision.Reason.REQUEST_MISMATCH, RegistrationDecision.Reason.REQUEST_EXPIRED,
            RegistrationDecision.Reason.REGISTRATION_CLOSED, RegistrationDecision.Reason.REGISTRATION_NOT_STARTED,
            RegistrationDecision.Reason.DEADLINE_REACHED,
            RegistrationDecision.Reason.EVENT_CANCELLED).stream().filter(decision.reasons()::contains).map(reason -> switch (reason) {
                case REQUEST_MISMATCH -> "REQUEST_MISMATCH";
                case REQUEST_EXPIRED -> "REQUEST_EXPIRED";
                case REGISTRATION_CLOSED -> "REGISTRATION_CLOSED";
                case REGISTRATION_NOT_STARTED -> "REGISTRATION_NOT_STARTED";
                case DEADLINE_REACHED -> "DEADLINE_REACHED";
                case EVENT_CANCELLED -> "EVENT_CANCELLED";
            }).toList();
    }
}
