package cn.edu.club.registration.application;

import cn.edu.club.registration.persistence.MyRegistrationsRepository;
import cn.edu.club.security.ResourceNotFoundException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatterBuilder;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 每次请求内计数、当前结果、历史和候补位置共享一个只读快照。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class MyRegistrationsService {
    private final MyRegistrationsRepository repository;
    public MyRegistrationsService(MyRegistrationsRepository repository) { this.repository = repository; }
    public record Item(String registrationId, String eventId, String eventTitle, String clubName,
            String startsAt, String deadline, String eventLifecycle, boolean registrationClosed,
            String round, String version, String participationState, String registeredAt,
            Long waitlistPosition, String publicCancellationReason) {}
    public record Activity(String eventTitle, String clubName, String location, String startsAt,
            String deadline, String eventLifecycle, boolean registrationClosed, String publicCancellationReason) {}
    public record History(String historyId, String round, String versionAfter, String action,
            String fromState, String toState, String occurredAt, String activityCancellationReason, String ownCancellationReason) {}
    public record Page<T>(List<T> items, int page, int size, long totalElements, long totalPages) {}
    public record Detail(Item current, Activity activity, Page<History> history) {}
    public Page<Item> list(long userId, int page, int size, String state) {
        long count = repository.count(userId, state);
        return new Page<>(repository.list(userId, state, size, Math.multiplyExact(page, size)).stream()
                .map(MyRegistrationsService::item).toList(), page, size, count, pages(count,size));
    }
    public Detail detail(long userId, long id, int page, int size) {
        var rows = repository.current(userId, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException();
        var row = rows.get(0);
        long count = repository.historyCount(userId,id);
        var history = repository.history(userId,id,size,Math.multiplyExact(page,size)).stream().map(h -> new History(
                text(h,"history_id"),text(h,"round_no"),text(h,"version_after"),text(h,"action"),
                text(h,"from_state"),text(h,"to_state"),time(h,"occurred_at"),text(h,"activity_reason"),text(h,"own_reason"))).toList();
        return new Detail(item(row),new Activity(text(row,"title"),text(row,"club_name"),text(row,"location"),
                time(row,"starts_at"),time(row,"deadline"),text(row,"lifecycle"),closed(row),text(row,"public_reason")),
                new Page<>(history,page,size,count,pages(count,size)));
    }
    private static long pages(long count,int size) { return count/size+(count%size==0?0:1); }
    private static Item item(Map<String,Object> r) {
        return new Item(text(r,"registration_id"),text(r,"event_id"),text(r,"title"),text(r,"club_name"),
                time(r,"starts_at"),time(r,"deadline"),text(r,"lifecycle"),closed(r),text(r,"round_no"),
                text(r,"version_no"),text(r,"visible_state"),time(r,"registered_at"),
                r.get("position_now")==null?null:((Number)r.get("position_now")).longValue(),text(r,"public_reason"));
    }
    private static boolean closed(Map<String,Object> r) {
        Object value=r.get("registration_closed"); return value instanceof Boolean b?b:((Number)value).intValue()!=0;
    }
    private static String text(Map<String,Object> r,String key) { return r.get(key)==null?null:r.get(key).toString(); }
    private static String time(Map<String,Object> r,String key) {
        Object value=r.get(key); if(value==null)return null;
        LocalDateTime local=value instanceof Timestamp t?t.toLocalDateTime():(LocalDateTime)value;
        return new DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(local.toInstant(ZoneOffset.UTC));
    }
}
