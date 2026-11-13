package cn.edu.club.registration.application;

import cn.edu.club.event.*;
import cn.edu.club.registration.domain.EventInvalidationPlan;
import cn.edu.club.registration.persistence.EventInvalidationReader;
import cn.edu.club.security.*;
import java.time.*;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** 仅加入B的取消事务，不拥有活动状态写入权。 */
@Service
@org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization
@Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
public class EventRegistrationInvalidationService implements EventCancellationRegistrationPort {
    private final JdbcTemplate jdbc;
    private final EventRegistrationAccess events;
    private final AccessAuthorizer access;
    private final EventInvalidationReader reader;
    public EventRegistrationInvalidationService(JdbcTemplate jdbc, EventRegistrationAccess events, AccessAuthorizer access) {
        this.jdbc=jdbc;this.events=events;this.access=access;this.reader=new EventInvalidationReader(jdbc);
        Integer residual=jdbc.queryForObject("SELECT COUNT(*) FROM registration_current r JOIN club_event e ON e.event_id=r.event_id WHERE e.lifecycle='CANCELLED' AND r.state IN ('EFFECTIVE','PROMOTED','WAITLISTED')",Integer.class);
        if(residual==null || residual!=0)throw new IllegalStateException("已取消活动存在参与残留，失效适配器拒绝启用；须独立审计治理");
    }
    public void invalidate(long eventId,long actorUserId,Instant cancelledAt,String publicReason) {
        var actor=access.requireRole(UserRole.ADMIN);
        if(actorUserId<=0 || actor.userId()!=actorUserId)throw new IllegalArgumentException("取消操作者与可信管理员不一致");
        Objects.requireNonNull(cancelledAt);Objects.requireNonNull(publicReason);
        if(!cancelledAt.equals(cancelledAt.truncatedTo(java.time.temporal.ChronoUnit.MILLIS)))
            throw new IllegalArgumentException("取消时间必须为UTC毫秒");
        var event=events.lockForRegistration(eventId); // 实际连接、隔离级别及共同活动行锁检查。
        if(!EventLifecycle.CANCELLED.equals(event.lifecycle().code()) || !publicReason.equals(event.publicCancellationReason()))
            throw new IllegalStateException("活动必须已在同一事务取消并保存相同公开原因");
        var plan=EventInvalidationPlan.select(reader.lockParticipating(eventId));
        for(var target:plan) {
            long next=Math.addExact(target.versionBefore(),1);
            int changed=jdbc.update("UPDATE registration_current SET state='EVENT_INVALIDATED',version_no=? WHERE event_id=? AND registration_id=? AND round_no=? AND version_no=? AND state=?",
                next,eventId,target.registrationId(),target.round(),target.versionBefore(),target.fromState().name());
            if(changed!=1)throw new IllegalStateException("报名失效前置状态改变");
            // 刻意不插executor_type/trigger_source：EVENT_CANCEL沿用V8兼容语义，不套用PROMOTE。
            int appended=jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason) SELECT registration_id,round_no,version_no,'EVENT_CANCEL',?,'EVENT_INVALIDATED',?,?,wait_seq,? FROM registration_current WHERE registration_id=? AND event_id=?",
                target.fromState().name(),LocalDateTime.ofInstant(cancelledAt,ZoneOffset.UTC),actorUserId,publicReason,target.registrationId(),eventId);
            if(appended!=1)throw new IllegalStateException("报名失效历史不一致");
        }
    }
}

