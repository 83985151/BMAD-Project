package cn.edu.club.event;

import cn.edu.club.club.ClubService;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.ResourceNotFoundException;
import cn.edu.club.security.UserRole;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class EventRegistrationClosureService {
    private final EventCreationRepository events;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    public EventRegistrationClosureService(EventCreationRepository events, ClubService clubs,
            AccessAuthorizer access, BusinessTime time) {
        this.events=events; this.clubs=clubs; this.access=access; this.time=time;
    }
    public record Result(ManagerEventController.EventView event, String closureToken, boolean eligible,
                         String code, String message) {}
    private EventCreationRepository.Event authorized(long eventId) {
        var user=access.requireRole(UserRole.CLUB_MANAGER);
        events.requireClosureTransaction();
        var event=events.lock(eventId).orElseThrow(ResourceNotFoundException::new);
        var membership=clubs.lockMembership(user.userId(),false);
        access.requireSameClub(event.clubId(), uid -> uid==user.userId()?membership.clubId():null);
        clubs.requireActiveClub(event.clubId());
        return event;
    }
    private Result result(EventCreationRepository.Event event) {
        boolean published="PUBLISHED".equals(event.lifecycle());
        if (!published) return view(event,false,"EVENT_STATE_REJECTED","当前活动状态不允许关闭报名。");
        if (event.registrationClosed()) return view(event,false,"REGISTRATION_CLOSED","报名已关闭，已有记录保留，首版不提供重新开放。");
        if (event.deadline()==null || !time.now().isBefore(event.deadline()))
            return view(event,false,"REGISTRATION_DEADLINE_REACHED","报名已截止，不能首次手动关闭。");
        return view(event,true,"REGISTRATION_OPEN","可手动关闭报名；关闭后禁止新增及自动转正，截止前仍可取消，已有记录保留。");
    }
    private Result view(EventCreationRepository.Event event, boolean eligible, String code, String message) {
        return new Result(ManagerEventController.EventView.from(event),PendingEventEditService.editToken(event),eligible,code,message);
    }
    public Result read(long eventId) { return result(authorized(eventId)); }
    public Result close(long eventId, JsonNode body, String ifMatch) {
        access.requireRole(UserRole.CLUB_MANAGER);
        if(body==null || !body.isObject() || body.size()!=0)
            throw EventCreationInput.invalid("request","关闭报名仅接受空对象，不允许指定身份、状态或其他字段");
        var event=authorized(eventId);
        // Reject cancelled and unknown states before applying the read-only BR-08 retry.
        if(!"PUBLISHED".equals(event.lifecycle())) throw new PendingEventConflict("当前活动状态不允许关闭报名，请核实最新活动。");
        if(event.registrationClosed()) return result(event);
        if(!PendingEventEditService.editToken(event).equals(ifMatch))
            throw new PendingEventConflict("活动已变更或缺少有效快照，请核实后再确认关闭报名。");
        if(event.deadline()==null || !time.now().isBefore(event.deadline()))
            throw new PendingEventConflict("报名已截止，不能首次手动关闭。");
        events.closeRegistration(eventId);
        return result(events.find(eventId,event.clubId()).orElseThrow(ResourceNotFoundException::new));
    }
}
