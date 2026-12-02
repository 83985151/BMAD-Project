package cn.edu.club.event;

import cn.edu.club.club.ClubService;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.ResourceNotFoundException;
import cn.edu.club.security.UserRole;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class EventCreationService {
    private final EventCreationRepository events;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    public EventCreationService(EventCreationRepository events, ClubService clubs, AccessAuthorizer access, BusinessTime time) {
        this.events = events; this.clubs = clubs; this.access = access; this.time = time;
    }
    public EventCreationRepository.Event create(JsonNode body) {
        var user = access.requireRole(UserRole.CLUB_MANAGER);
        var input = EventCreationInput.parse(body);
        // No existing event row: serialize with reassignment and disable through user -> membership -> club.
        var membership = clubs.lockMembership(user.userId(), true);
        access.requireSameClub(membership.clubId(), id -> id == user.userId() ? membership.clubId() : null);
        var now = time.now();
        if (!now.isBefore(input.deadline())) throw EventCreationInput.invalid("deadline", "报名截止时间须晚于服务器当前时间");
        if (input.registrationStartsAt() != null && !input.registrationStartsAt().isBefore(input.deadline()))
            throw EventCreationInput.invalid("registrationStartsAt", "报名开始时间须早于报名截止时间");
        if (!input.deadline().isBefore(input.startsAt())) throw EventCreationInput.invalid("startsAt", "活动开始时间须晚于报名截止时间");
        long eventId = events.insert(membership.clubId(), input, now);
        return events.find(eventId, membership.clubId()).orElseThrow(ResourceNotFoundException::new);
    }
    public List<EventCreationRepository.Event> list() {
        var user = access.requireRole(UserRole.CLUB_MANAGER);
        var membership = clubs.lockMembership(user.userId(), false);
        access.requireSameClub(membership.clubId(), id -> id == user.userId() ? membership.clubId() : null);
        return events.list(membership.clubId());
    }
    public EventCreationRepository.Event read(long eventId) {
        var user = access.requireRole(UserRole.CLUB_MANAGER);
        var membership = clubs.lockMembership(user.userId(), false);
        var event = events.find(eventId, membership.clubId()).orElseThrow(ResourceNotFoundException::new);
        access.requireSameClub(event.clubId(), id -> id == user.userId() ? membership.clubId() : null);
        return event;
    }
}
