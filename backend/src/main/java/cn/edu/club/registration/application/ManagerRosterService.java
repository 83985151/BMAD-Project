package cn.edu.club.registration.application;

import cn.edu.club.registration.persistence.ManagerRosterRepository;
import cn.edu.club.club.ClubService;
import cn.edu.club.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatterBuilder;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ManagerRosterService {
    private final ManagerRosterRepository repository;
    private final ClubService clubs;
    private final AccessAuthorizer access;
    private final TransactionTemplate snapshot;
    public ManagerRosterService(ManagerRosterRepository repository,ClubService clubs,AccessAuthorizer access,PlatformTransactionManager transactions) {
        this.repository=repository;this.clubs=clubs;this.access=access;
        snapshot=new TransactionTemplate(transactions);snapshot.setReadOnly(true);snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }
    public record Activity(String eventId,String title,String lifecycle,boolean registrationClosed,int capacity,String publicCancellationReason) {}
    public record Summary(long effectiveCount,long waitlistedCount) {}
    public record Current(String registrationId,String studentIdentifier,String round,String participationState,String registeredAt,Long waitlistPosition) {}
    public record History(String historyId,String registrationId,String studentIdentifier,String round,String versionAfter,String action,String fromState,String toState,String occurredAt,String roundRegisteredAt,boolean isLatestRound,String activityCancellationReason) {}
    public record Roster(Activity activity,Summary summary,String view,String evaluatedAt,int page,int size,long totalElements,long totalPages,List<?> items) {}
    public Roster read(long event,String view,int page,int size) {
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Roster requires an independent RR transaction");
        return snapshot.execute(status -> {
            final String evaluatedAt = format(Instant.now());
            var user=access.requireRole(UserRole.CLUB_MANAGER);
            long club=clubs.findMembership(user.userId()).orElseThrow(ResourceNotFoundException::new).clubId();
            access.requireSameClub(club,id -> club);
            var rows=repository.activity(event,club);if(rows.isEmpty())throw new ResourceNotFoundException();var a=rows.get(0);
            var activity=new Activity(text(a,"event_id"),text(a,"title"),text(a,"lifecycle"),bool(a,"registration_closed"),((Number)a.get("capacity")).intValue(),text(a,"public_reason"));
            var summary=new Summary(repository.count(event,club,"EFFECTIVE"),repository.count(event,club,"WAITLISTED"));
            long count=repository.count(event,club,view);int offset=Math.multiplyExact(page,size);
            List<?> items=view.equals("HISTORY")?repository.history(event,club,size,offset).stream().map(ManagerRosterService::history).toList():repository.current(event,club,view,size,offset).stream().map(ManagerRosterService::current).toList();
            return new Roster(activity,summary,view,evaluatedAt,page,size,count,count/size+(count%size==0?0:1),items);
        });
    }
    public record ExportSnapshot(Activity activity,Summary summary,String evaluatedAt,List<Current> effective,List<Current> waitlisted,List<History> history) {
        public ExportSnapshot { effective=List.copyOf(effective);waitlisted=List.copyOf(waitlisted);history=List.copyOf(history); }
    }
    public ExportSnapshot readExportSnapshot(long event) {
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Roster requires an independent RR transaction");
        return snapshot.execute(status -> {
            String evaluatedAt=format(Instant.now());
            var user=access.requireRole(UserRole.CLUB_MANAGER);
            long club=clubs.findMembership(user.userId()).orElseThrow(ResourceNotFoundException::new).clubId();
            access.requireSameClub(club,id -> club);
            var rows=repository.activity(event,club);if(rows.isEmpty())throw new ResourceNotFoundException();var a=rows.get(0);
            var activity=new Activity(text(a,"event_id"),text(a,"title"),text(a,"lifecycle"),bool(a,"registration_closed"),((Number)a.get("capacity")).intValue(),text(a,"public_reason"));
            var effective=repository.allCurrent(event,club,"EFFECTIVE").stream().map(ManagerRosterService::current).toList();
            var waitlisted=repository.allCurrent(event,club,"WAITLISTED").stream().map(ManagerRosterService::current).toList();
            var history=repository.allHistory(event,club).stream().map(ManagerRosterService::history).toList();
            return new ExportSnapshot(activity,new Summary(effective.size(),waitlisted.size()),evaluatedAt,effective,waitlisted,history);
        });
    }
    private static Current current(Map<String,Object> r) { return new Current(text(r,"registration_id"),text(r,"username"),text(r,"round_no"),text(r,"state"),time(r,"registered_at"),r.get("position_now")==null?null:((Number)r.get("position_now")).longValue()); }
    private static History history(Map<String,Object> r) { return new History(text(r,"history_id"),text(r,"registration_id"),text(r,"username"),text(r,"round_no"),text(r,"version_after"),text(r,"action"),text(r,"from_state"),text(r,"to_state"),time(r,"occurred_at"),time(r,"round_registered_at"),bool(r,"latest_round"),text(r,"activity_reason")); }
    private static String text(Map<String,Object> r,String k){return r.get(k)==null?null:r.get(k).toString();}
    private static boolean bool(Map<String,Object> r,String k){Object v=r.get(k);return v instanceof Boolean b?b:((Number)v).intValue()!=0;}
    private static String format(Instant value){return new DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(value);}
    private static String time(Map<String,Object> r,String k){Object v=r.get(k);return v==null?null:format((v instanceof Timestamp t?t.toLocalDateTime():(LocalDateTime)v).toInstant(ZoneOffset.UTC));}
}
