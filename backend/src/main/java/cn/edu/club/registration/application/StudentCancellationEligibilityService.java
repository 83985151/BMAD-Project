package cn.edu.club.registration.application;

import cn.edu.club.event.EventLifecycle;
import cn.edu.club.event.EventRegistrationAccess;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.UserRole;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本人取消的内部资格判断，不执行取消、释放名额或递补，不提供HTTP入口。
 * 结果只是即时快照；未来取消写服务必须在其同一事务内重新判断，不能缓存为许可。
 */
@Service
public class StudentCancellationEligibilityService {
    private final AccessAuthorizer access;
    private final EventRegistrationAccess events;
    private final JdbcRegistrationRepository registrations;
    private final BusinessTime time;

    public StudentCancellationEligibilityService(AccessAuthorizer access, EventRegistrationAccess events,
            JdbcRegistrationRepository registrations, BusinessTime time) {
        this.access = access;
        this.events = events;
        this.registrations = registrations;
        this.time = time;
    }

    public enum Reason { ELIGIBLE, EVENT_NOT_PUBLISHED, DEADLINE_REACHED, NO_CANCELLABLE_REGISTRATION }
    public record Result(boolean eligible, Reason reason, Instant evaluatedAt) {}

    /** 加入已有取消事务，或独立开启同活动锁的非只读READ_COMMITTED资格事务。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Result evaluate(long eventId) {
        var student = access.requireRole(UserRole.STUDENT);
        var event = events.lockForRegistration(eventId);
        var current = registrations.current(student.userId(), eventId);
        var now = time.now();
        // 手动关闭及社团停用不阻止合规本人取消；不复用新增报名的社团门禁。
        if (!EventLifecycle.PUBLISHED.equals(event.lifecycle().code()))
            return new Result(false, Reason.EVENT_NOT_PUBLISHED, now);
        if (!now.isBefore(event.deadline()))
            return new Result(false, Reason.DEADLINE_REACHED, now);
        if (current.isEmpty() || !current.orElseThrow().participating())
            return new Result(false, Reason.NO_CANCELLABLE_REGISTRATION, now);
        return new Result(true, Reason.ELIGIBLE, now);
    }
}
