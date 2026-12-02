package cn.edu.club.event;

import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED, rollbackFor=Exception.class)
public class EventCancellationService {
    private final EventCreationRepository events;
    private final EventCancellationRepository cancellations;
    private final EventReviewService reviews;
    private final ObjectProvider<EventCancellationRegistrationPort> registrations;
    private final AccessAuthorizer access;
    private final BusinessTime time;
    private final ObjectMapper mapper;
    public EventCancellationService(EventCreationRepository events,EventCancellationRepository cancellations,
            EventReviewService reviews,ObjectProvider<EventCancellationRegistrationPort> registrations,
            AccessAuthorizer access,BusinessTime time,ObjectMapper mapper) {
        this.events=events;this.cancellations=cancellations;this.reviews=reviews;this.registrations=registrations;
        this.access=access;this.time=time;this.mapper=mapper;
    }
    public record Detail(ManagerEventController.EventView event, EventCancellationRepository.Cancellation cancellation, String cancellationToken, String clubName) {}
    private record Snapshot(ManagerEventController.EventView event,String reviewToken,EventCancellationRepository.Cancellation cancellation) {}
    public List<ManagerEventController.EventView> published(long afterId) {
        access.requireRole(UserRole.ADMIN);
        if(afterId<0)throw EventCreationInput.invalid("afterId","分页游标须为非负整数");
        return events.publishedQueue(afterId).stream().map(ManagerEventController.EventView::from).toList();
    }
    public Detail read(long id) {
        access.requireRole(UserRole.ADMIN);
        return detail(events.lock(id).orElseThrow(ResourceNotFoundException::new));
    }
    private Detail detail(EventCreationRepository.Event event) {
        var cancellation=cancellations.latest(event.eventId()).orElse(null);
        String token=digest(encode(new Snapshot(ManagerEventController.EventView.from(event),reviews.latestToken(event),cancellation)));
        return new Detail(ManagerEventController.EventView.from(event),cancellation,token,reviews.clubName(event.clubId()));
    }
    public Detail cancel(long id,JsonNode body,String ifMatch) {
        var actor=access.requireRole(UserRole.ADMIN);
        String reason=reason(body);
        var event=events.lock(id).orElseThrow(ResourceNotFoundException::new);
        var before=detail(event);
        // A valid repeat is read-only, including when C is absent. Never replace the original reason.
        if("CANCELLED".equals(event.lifecycle()))return before;
        if(!"PUBLISHED".equals(event.lifecycle()) || !before.cancellationToken().equals(ifMatch))
            throw new EventCancellationFailure("EVENT_CONFLICT","取消快照已失效或活动不可取消，请核实最新结果。");
        var adapters=registrations.stream().toList();
        if(adapters.size()!=1)throw new EventCancellationFailure("EVENT_CANCELLATION_DEPENDENCY_NOT_READY","报名失效服务未就绪，活动未取消。请联系维护人员完成唯一生产适配器接入。");
        var now=time.now();
        long connection=events.requireWriteTransaction();
        cancellations.cancel(id,reason);
        adapters.get(0).invalidate(id,actor.userId(),now,reason);
        if(connection!=events.requireWriteTransaction())throw new IllegalStateException("Cancellation connection changed");
        cancellations.append(id,actor.userId(),now,reason,encode(before));
        return detail(events.lock(id).orElseThrow(ResourceNotFoundException::new));
    }
    static String reason(JsonNode body) {
        if(body==null || !body.isObject() || body.size()!=1 || !body.has("reason") || !body.get("reason").isTextual())
            throw EventCreationInput.invalid("reason","只允许提交纯文本公开原因 reason");
        String value=body.get("reason").textValue().replaceAll("(?U)^\\s+|\\s+$","");
        if(value.isEmpty() || value.codePointCount(0,value.length())>1000)
            throw EventCreationInput.invalid("reason","公开原因去除首尾空白后须为1–1000个Unicode字符");
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isHighSurrogate(c)) { if(++i>=value.length() || !Character.isLowSurrogate(value.charAt(i)))throw EventCreationInput.invalid("reason","原因包含无效字符"); }
            else if(Character.isLowSurrogate(c))throw EventCreationInput.invalid("reason","原因包含无效字符");
        }
        return value;
    }
    private String encode(Object value) {
        try{return mapper.writeValueAsString(value);}catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}
    }
    private static String digest(String value) {
        try{return "\""+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)))+"\"";}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
