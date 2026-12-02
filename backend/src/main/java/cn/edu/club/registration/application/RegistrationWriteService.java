package cn.edu.club.registration.application;

import cn.edu.club.event.*;
import cn.edu.club.time.BusinessTime;
import cn.edu.club.registration.domain.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import java.util.*;
import cn.edu.club.club.ClubService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** 首次及合法重报内部事务入口；调用方须完成可信身份及授权，不提供 HTTP 接口。 */
@Service
public class RegistrationWriteService {
    private final EventRegistrationAccess events;
    private final BusinessTime time;
    private final JdbcRegistrationRepository repository;
    private final ClubService clubs;
    private final RegistrationDecisionPolicy policy=new RegistrationDecisionPolicy();

    public RegistrationWriteService(EventRegistrationAccess events,BusinessTime time,
            JdbcRegistrationRepository repository,ClubService clubs) {
        this.events=events;this.time=time;this.repository=repository;
        this.clubs=Objects.requireNonNull(clubs);
    }
    public enum Outcome { CREATED, DECISION_ONLY, OUTSIDE_FIRST_SLICE }
    /** 调用方须先判断 outcome；decision 中的创建意图不能单独作为成功依据。 */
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
        var activity=new Activity(cancelled,event.registrationClosed(),event.deadline(),event.capacity(),repository.occupied(command.eventId()),event.registrationStartsAt());
        var decision=policy.decide(new RegistrationFacts(activity,now,command.request(),current,matched,origin));
        boolean create=decision.kind()==RegistrationDecision.Kind.CREATE_EFFECTIVE || decision.kind()==RegistrationDecision.Kind.CREATE_WAITLISTED;
        if(!create)return new Result(Outcome.DECISION_ONLY,Optional.of(decision),decision.currentResult());
        // 仅新增检查真实社团；活动锁→社团共享锁，同一事务持有至提交。
        // 不存在/停用抛 ClubFailure，异常传播使外层事务回滚。
        clubs.requireActiveClub(event.clubId());
        // 社团共享锁也可能等待；取得全部资格锁后重新读取时间，不能沿用等锁前的截止判断。
        now=time.now();
        decision=policy.decide(new RegistrationFacts(activity,now,command.request(),current,matched,origin));
        if(decision.kind()!=RegistrationDecision.Kind.CREATE_EFFECTIVE && decision.kind()!=RegistrationDecision.Kind.CREATE_WAITLISTED)
            return new Result(Outcome.DECISION_ONLY,Optional.of(decision),decision.currentResult());
        boolean waiting=decision.kind()==RegistrationDecision.Kind.CREATE_WAITLISTED;
        Long sequence=waiting?repository.nextWaitSequence(command.eventId()):null;
        CurrentRegistration saved;
        if(current.isEmpty()) {
            saved=repository.insertFirst(command.trustedUserId(),command.eventId(),waiting?ParticipationState.WAITLISTED:ParticipationState.EFFECTIVE,now,sequence);
            repository.appendCreationHistory(saved,command.trustedUserId());
            repository.saveFirstIntent(saved,command.trustedUserId(),command.eventId(),command.request());
        } else {
            saved=repository.updateForReapply(current.orElseThrow(),command.trustedUserId(),command.eventId(),waiting?ParticipationState.WAITLISTED:ParticipationState.EFFECTIVE,now,sequence);
            repository.appendReapplyHistory(saved,command.trustedUserId());
            repository.saveReapplyIntent(saved,command.trustedUserId(),command.eventId(),command.request());
        }
        return new Result(Outcome.CREATED,Optional.of(decision),Optional.of(saved));
    }
}
