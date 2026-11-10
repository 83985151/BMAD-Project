package cn.edu.club.registration.application;

import cn.edu.club.event.*;
import cn.edu.club.time.BusinessTime;
import cn.edu.club.registration.domain.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** 首次报名内部事务入口；调用方须完成可信身份及授权，不提供 HTTP 接口。 */
@Service
public class RegistrationWriteService {
    private final EventRegistrationAccess events;
    private final BusinessTime time;
    private final JdbcRegistrationRepository repository;
    private final ClubEligibility clubEligibility;
    private final RegistrationDecisionPolicy policy=new RegistrationDecisionPolicy();

    public RegistrationWriteService(EventRegistrationAccess events,BusinessTime time,
            JdbcRegistrationRepository repository,ObjectProvider<ClubEligibility> eligibility) {
        this.events=events;this.time=time;this.repository=repository;
        this.clubEligibility=eligibility.getIfAvailable();
    }
    /** 社团状态真实服务尚未接入；无提供者必须停止新增，不默认启用。 */
    public interface ClubEligibility { boolean active(long clubId); }
    public enum Outcome { CREATED, DECISION_ONLY, CLUB_UNRESOLVED, CLUB_DISABLED, OUTSIDE_FIRST_SLICE }
    public record Result(Outcome outcome,Optional<RegistrationDecision> decision,Optional<CurrentRegistration> current) {}
    public record Command(long trustedUserId,long eventId,Request request) {
        public Command {
            if(trustedUserId<=0 || eventId<=0)throw new IllegalArgumentException("可信用户及活动ID必须为正数");
            Objects.requireNonNull(request);JdbcRegistrationRepository.requestBytes(request.requestId());
        }
    }
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Result register(Command command) {
        Objects.requireNonNull(command);
        LockedEvent event=events.lockForRegistration(command.eventId());
        var now=time.now();
        boolean cancelled=event.lifecycle().cancelledForRegistration();
        var current=repository.current(command.trustedUserId(),command.eventId());
        var matched=repository.request(command.trustedUserId(),command.eventId(),command.request().requestId());
        var origin=current.map(c -> repository.creation(c.id(),c.round()));
        var decision=policy.decide(new RegistrationFacts(
            new Activity(cancelled,event.registrationClosed(),event.deadline(),event.capacity(),repository.occupied(command.eventId())),
            now,command.request(),current,matched,origin));
        boolean create=decision.kind()==RegistrationDecision.Kind.CREATE_EFFECTIVE || decision.kind()==RegistrationDecision.Kind.CREATE_WAITLISTED;
        if(!create)return new Result(Outcome.DECISION_ONLY,Optional.of(decision),decision.currentResult());
        // 即使策略已能判断重报，本切片也不执行重报写入。
        if(current.isPresent() || command.request().preconditions().state()!=ExpectedState.ABSENT)
            return new Result(Outcome.OUTSIDE_FIRST_SLICE,Optional.of(decision),Optional.empty());
        if(clubEligibility==null)return new Result(Outcome.CLUB_UNRESOLVED,Optional.of(decision),Optional.empty());
        if(!clubEligibility.active(event.clubId()))return new Result(Outcome.CLUB_DISABLED,Optional.of(decision),Optional.empty());
        boolean waiting=decision.kind()==RegistrationDecision.Kind.CREATE_WAITLISTED;
        Long sequence=waiting?repository.nextWaitSequence(command.eventId()):null;
        var saved=repository.insertFirst(command.trustedUserId(),command.eventId(),waiting?ParticipationState.WAITLISTED:ParticipationState.EFFECTIVE,now,sequence);
        repository.appendCreationHistory(saved,command.trustedUserId());
        repository.saveFirstIntent(saved,command.trustedUserId(),command.eventId(),command.request());
        return new Result(Outcome.CREATED,Optional.of(decision),Optional.of(saved));
    }
}
