package cn.edu.club.event;

import cn.edu.club.club.ClubService;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED, rollbackFor=Exception.class)
public class RejectedEventResubmitService {
    private final EventCreationRepository events; private final EventReviewRepository reviews;
    private final EventReviewService reviewer; private final ClubService clubs;
    private final AccessAuthorizer access; private final BusinessTime time;
    public RejectedEventResubmitService(EventCreationRepository events,EventReviewRepository reviews,EventReviewService reviewer,
                                       ClubService clubs,AccessAuthorizer access,BusinessTime time) {
        this.events=events;this.reviews=reviews;this.reviewer=reviewer;this.clubs=clubs;this.access=access;this.time=time;
    }
    public EventCreationRepository.Event resubmit(long id,JsonNode body,String ifMatch) {
        var user=access.requireRole(UserRole.CLUB_MANAGER);
        var input=EventCreationInput.parse(body);
        var event=events.lock(id).orElseThrow(ResourceNotFoundException::new);
        var membership=clubs.lockMembership(user.userId(),false);
        access.requireSameClub(event.clubId(),uid -> uid==user.userId()?membership.clubId():null);
        clubs.requireActiveClub(event.clubId());
        if(!"REJECTED".equals(event.lifecycle()) || !reviewer.latestToken(event).equals(ifMatch))
            throw new PendingEventConflict("重提快照已失效，请核实最新活动和处理意见。");
        var now=time.now();
        if(!now.isBefore(input.deadline())) throw EventCreationInput.invalid("deadline","报名截止时间须晚于服务器当前时间");
        if(input.registrationStartsAt()!=null && !input.registrationStartsAt().isBefore(input.deadline()))
            throw EventCreationInput.invalid("registrationStartsAt","报名开始时间须早于报名截止时间");
        if(!input.deadline().isBefore(input.startsAt())) throw EventCreationInput.invalid("startsAt","活动开始时间须晚于报名截止时间");
        events.update(id,input);reviews.transition(id,"PENDING_REVIEW");
        return events.find(id,event.clubId()).orElseThrow(ResourceNotFoundException::new);
    }
}
