package cn.edu.club.event;

import cn.edu.club.club.ClubService;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class EventReviewService {
    private final EventCreationRepository events;
    private final EventReviewRepository reviews;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    private final ObjectMapper mapper;
    public EventReviewService(EventCreationRepository events, EventReviewRepository reviews, ClubService clubs,
                              AccessAuthorizer access, BusinessTime time, ObjectMapper mapper) {
        this.events=events; this.reviews=reviews; this.clubs=clubs; this.access=access; this.time=time; this.mapper=mapper;
    }
    public record QueueItem(String eventId, String clubId, String clubName, String title, String content, String location,
                            java.time.Instant startsAt, java.time.Instant deadline, int capacity, java.time.Instant createdAt,
                            String lifecycle, boolean registrationClosed, String publicCancellationReason, String editToken,
                            java.time.Instant registrationStartsAt) {
        static QueueItem from(EventCreationRepository.Event event, String clubName) {
            var view = ManagerEventController.EventView.from(event);
            return new QueueItem(view.eventId(), view.clubId(), clubName, view.title(), view.content(), view.location(),
                view.startsAt(), view.deadline(), view.capacity(), view.createdAt(), view.lifecycle(), view.registrationClosed(),
                view.publicCancellationReason(), view.editToken(), view.registrationStartsAt());
        }
    }
    public record Detail(ManagerEventController.EventView event, List<EventReviewRepository.Review> history, String reviewToken, String clubName) {}
    public record Outcome(String action, String opinion, java.time.Instant reviewedAt) {}
    public record ManagerResult(ManagerEventController.EventView event, Outcome latestOutcome, String reviewToken) {}
    public List<QueueItem> queue(long afterId) {
        access.requireRole(UserRole.ADMIN);
        if (afterId < 0) throw EventCreationInput.invalid("afterId", "分页游标须为非负整数");
        var names = clubNames();
        return events.pendingQueue(afterId).stream()
            .map(event -> QueueItem.from(event, names.get(event.clubId())))
            .toList();
    }
    public Detail read(long id) {
        access.requireRole(UserRole.ADMIN);
        return detail(events.lock(id).orElseThrow(ResourceNotFoundException::new));
    }
    private record ReviewSnapshot(ManagerEventController.EventView event, String latestReviewId, String latestReviewDigest) {}
    private ReviewSnapshot snapshot(EventCreationRepository.Event event, List<EventReviewRepository.Review> history) {
        return snapshot(event, history.isEmpty()?null:history.get(history.size()-1));
    }
    private ReviewSnapshot snapshot(EventCreationRepository.Event event, EventReviewRepository.Review latest) {
        return new ReviewSnapshot(ManagerEventController.EventView.from(event), latest==null?null:latest.reviewId(),
            latest==null?null:token(encode(latest)));
    }
    Detail detail(EventCreationRepository.Event event) {
        var history=reviews.history(event.eventId());
        return new Detail(ManagerEventController.EventView.from(event), history, token(encode(snapshot(event,history))), clubNames().get(event.clubId()));
    }
    private Map<Long, String> clubNames() {
        var names = new HashMap<Long, String>();
        for (var club : clubs.list()) names.put(club.clubId(), club.name());
        return names;
    }
    String clubName(long clubId) { return clubNames().get(clubId); }
    String latestToken(EventCreationRepository.Event event) {
        return token(encode(snapshot(event,reviews.latest(event.eventId()).orElse(null))));
    }
    public ManagerResult managerResult(long id) {
        var user=access.requireRole(UserRole.CLUB_MANAGER);
        var event=events.lock(id).orElseThrow(ResourceNotFoundException::new);
        var membership=clubs.lockMembership(user.userId(),false);
        access.requireSameClub(event.clubId(), uid -> uid==user.userId()?membership.clubId():null);
        var last=reviews.latest(id).orElse(null);
        return new ManagerResult(ManagerEventController.EventView.from(event),last==null?null:new Outcome(last.action(),last.opinion(),last.reviewedAt()), token(encode(snapshot(event,last))));
    }
    public Detail review(long id, boolean approve, JsonNode body, String ifMatch) {
        var user=access.requireRole(UserRole.ADMIN);
        String opinion=opinion(body,approve);
        var event=events.lock(id).orElseThrow(ResourceNotFoundException::new);
        var before=detail(event);
        if (!"PENDING_REVIEW".equals(event.lifecycle()) || !before.reviewToken().equals(ifMatch))
            throw new PendingEventConflict("审核快照已失效，请核实最新活动和处理结果。");
        // Disabled clubs and expired applications may still be rejected.
        if (approve) clubs.requireActiveClub(event.clubId());
        var now=time.now();
        if (approve && (event.deadline()==null || event.startsAt()==null || !now.isBefore(event.deadline()) || !event.deadline().isBefore(event.startsAt())))
            throw new PendingEventConflict("活动时间不符合发布条件，仍可填写意见驳回。");
        reviews.transition(id,approve?"PUBLISHED":"REJECTED");
        reviews.append(id,user.userId(),now,approve?"APPROVE":"REJECT",opinion,encode(snapshot(event,before.history())));
        return detail(events.lock(id).orElseThrow(ResourceNotFoundException::new));
    }
    private String encode(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private static String token(String value) {
        try { return "\""+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)))+"\""; }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    static String opinion(JsonNode body, boolean approve) {
        if(body==null || !body.isObject()) throw EventCreationInput.invalid("request","请求须为意见对象");
        body.fieldNames().forEachRemaining(key -> { if(!"opinion".equals(key)) throw EventCreationInput.invalid("request","只允许提交处理意见"); });
        var node=body.get("opinion");
        if(node!=null && !node.isTextual()) throw EventCreationInput.invalid("opinion","意见须为纯文本");
        String value=node==null?"":node.textValue().replaceAll("(?U)^\\s+|\\s+$","");
        if((!approve && value.isEmpty()) || value.codePointCount(0,value.length())>1000)
            throw EventCreationInput.invalid("opinion","驳回意见必填，处理意见最多1000个Unicode字符");
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isHighSurrogate(c)) { if(++i>=value.length() || !Character.isLowSurrogate(value.charAt(i))) throw EventCreationInput.invalid("opinion","文本包含无效字符"); }
            else if(Character.isLowSurrogate(c)) throw EventCreationInput.invalid("opinion","文本包含无效字符");
        }
        return value;
    }
}
