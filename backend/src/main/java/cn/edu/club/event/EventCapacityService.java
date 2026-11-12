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
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class EventCapacityService {
    private final EventCreationRepository events;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    private final List<RegistrationCapacitySupport> supports;
    public EventCapacityService(EventCreationRepository events, ClubService clubs, AccessAuthorizer access,
            BusinessTime time, List<RegistrationCapacitySupport> supports) {
        this.events = events; this.clubs = clubs; this.access = access; this.time = time;
        this.supports = List.copyOf(supports);
    }
    public record Snapshot(ManagerEventController.EventView event, boolean registrationCapacityReady,
                           Integer occupied, Integer remaining, boolean adjustable) {}
    public static class Failure extends RuntimeException {
        private final String code;
        public Failure(String code, String message) { super(message); this.code = code; }
        public String code() { return code; }
    }
    private Failure conflict(String message) { return new Failure("EVENT_CAPACITY_CONFLICT", message); }
    private RegistrationCapacitySupport support() { return supports.size() == 1 ? supports.get(0) : null; }
    private record Authorized(EventCreationRepository.Event event, boolean active) {}
    private Authorized authorized(long id) {
        var user = access.requireRole(UserRole.CLUB_MANAGER);
        events.requireCapacityTransaction();
        var event = events.lock(id).orElseThrow(ResourceNotFoundException::new);
        var membership = clubs.lockMembership(user.userId(), false);
        access.requireSameClub(event.clubId(), candidate -> candidate == user.userId() ? membership.clubId() : null);
        return new Authorized(event, "ACTIVE".equals(membership.status()));
    }
    public Snapshot read(long id) {
        var authorized = authorized(id);
        var event = authorized.event();
        // Membership includes the club status protected by the shared club lock.
        var now = time.now();
        var adapter = support();
        Integer occupied = adapter == null ? null : occupied(adapter, event);
        return snapshot(event, adapter != null, occupied,
            authorized.active() && "PUBLISHED".equals(event.lifecycle()) && now.isBefore(event.deadline()) && adapter != null);
    }
    public Snapshot adjust(long id, JsonNode body, String ifMatch) {
        access.requireRole(UserRole.CLUB_MANAGER);
        var input = EventCapacityInput.parse(body);
        var event = authorized(id).event();
        clubs.requireActiveClub(event.clubId());
        var now = time.now();
        if (!"PUBLISHED".equals(event.lifecycle()) || !now.isBefore(event.deadline()))
            throw conflict("当前状态或截止时间不允许调整容量，请核实最新活动。");
        if (!PendingEventEditService.editToken(event).equals(ifMatch))
            throw conflict("活动快照已变更或缺失，请核实后重新确认。");
        var adapter = support();
        if (adapter == null) throw new Failure("REGISTRATION_CAPACITY_NOT_READY", "报名容量协作尚未就绪，当前不能调整容量。");
        int before = occupied(adapter, event);
        if (input.capacity() < before) throw new EventInputFailure("capacity", "容量不能小于最新真实占额（含已转正者）：" + before);
        if (input.capacity() == event.capacity()) return snapshot(event, true, before, true);
        events.updateCapacity(id, input.capacity());
        int promoted = 0;
        if (input.capacity() > event.capacity() && !event.registrationClosed())
            promoted = adapter.promoteWaitlisted(id, now);
        if (promoted < 0 || promoted > input.capacity() - before)
            throw conflict("报名协作返回不合理的递补人数，容量调整已回滚。");
        var after = events.find(id, event.clubId()).orElseThrow(ResourceNotFoundException::new);
        var expected = new EventCreationRepository.Event(event.eventId(), event.clubId(), event.title(), event.content(),
            event.location(), event.startsAt(), event.deadline(), input.capacity(), event.createdAt(), event.lifecycle(),
            event.registrationClosed(), event.publicCancellationReason());
        if (!expected.equals(after)) throw conflict("容量协作改变了活动其他字段，调整已回滚。");
        int finalOccupied = occupied(adapter, after);
        if ((long) finalOccupied != (long) before + promoted)
            throw conflict("报名协作占额与递补结果不一致，容量调整已回滚。");
        return snapshot(after, true, finalOccupied, true);
    }
    private int occupied(RegistrationCapacitySupport adapter, EventCreationRepository.Event event) {
        int count = adapter.occupied(event.eventId());
        if (count < 0 || count > event.capacity()) throw conflict("报名协作返回不合理的占额，容量调整已停止。");
        return count;
    }
    private Snapshot snapshot(EventCreationRepository.Event event, boolean ready, Integer occupied, boolean adjustable) {
        return new Snapshot(ManagerEventController.EventView.from(event), ready, occupied,
            occupied == null ? null : event.capacity() - occupied, adjustable);
    }
}
