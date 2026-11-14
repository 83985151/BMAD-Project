package cn.edu.club.registration.application;

import cn.edu.club.club.ClubService;
import cn.edu.club.event.*;
import cn.edu.club.registration.domain.CapacityPromotionPlan;
import cn.edu.club.registration.persistence.*;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** B拥有外层事务；适配器只加入同一连接，禁止独立提交。 */
@Service
@Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
public class RegistrationCapacityService implements RegistrationCapacitySupport {
    private final EventRegistrationAccess events;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    private final JdbcRegistrationRepository registrations;
    private final CapacityWaitlistReader waiters;
    private final CapacityPromotionRepository promotions;
    public RegistrationCapacityService(EventRegistrationAccess events, ClubService clubs, AccessAuthorizer access,
            BusinessTime time, JdbcRegistrationRepository registrations, JdbcTemplate jdbc, CapacityPromotionRepository promotions) {
        this.events=events; this.clubs=clubs; this.access=access; this.time=time;
        this.registrations=registrations; this.waiters=new CapacityWaitlistReader(jdbc); this.promotions=promotions;
        Integer residual=jdbc.queryForObject("SELECT COUNT(*) FROM registration_current r JOIN club_event e ON e.event_id=r.event_id WHERE e.lifecycle='CANCELLED' AND r.state IN ('EFFECTIVE','PROMOTED','WAITLISTED')",Integer.class);
        if(residual==null || residual!=0) throw new IllegalStateException("已取消活动存在参与残留，容量适配器拒绝启用；须独立只读核对及治理");
    }
    public int occupied(long eventId) {
        events.lockForRegistration(eventId); // 复用严格事务校验并确认共同活动锁。
        return registrations.occupied(eventId);
    }
    public int promoteWaitlisted(long eventId, Instant decisionTime) {
        Objects.requireNonNull(decisionTime);
        var actor=access.requireRole(UserRole.CLUB_MANAGER);
        var event=events.lockForRegistration(eventId);
        var membership=clubs.lockMembership(actor.userId(),false);
        access.requireSameClub(event.clubId(), id -> id==actor.userId() ? membership.clubId() : null);
        clubs.requireActiveClub(event.clubId());
        var candidates=waiters.lockCurrentWaiters(eventId);
        event=events.lockForRegistration(eventId);
        var now=time.now(); // 所有必要锁取得后重新取时；不得使用传入的等待前时间。
        if(!EventLifecycle.PUBLISHED.equals(event.lifecycle().code()) || !now.isBefore(event.deadline()))
            throw new EventCapacityService.Failure("EVENT_CAPACITY_CONFLICT","候补锁后资格已改变，容量调整整体回滚");
        int count=registrations.occupied(eventId);
        var plan=CapacityPromotionPlan.create(event.capacity(),count,true,event.registrationClosed(),event.deadline(),now,actor.userId(),candidates);
        for(var p:plan) promotions.promote(eventId,p,now);
        return plan.size();
    }
}


