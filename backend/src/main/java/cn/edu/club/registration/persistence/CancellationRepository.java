package cn.edu.club.registration.persistence;

import cn.edu.club.registration.domain.RegistrationFacts.CurrentRegistration;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

/** Successful cancellation receipts; never reconstruct request identity from current state. */
@Repository
@Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
public class CancellationRepository {
    private final JdbcTemplate jdbc;
    public CancellationRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record Receipt(long userId, long eventId, String requestId, long registrationId, long round,
            long versionBefore, long versionAfter, String reason, Instant completedAt, String fromState) {}

    public Optional<Receipt> find(long userId,String requestId) {
        return jdbc.query("""
            SELECT c.*, h.registration_id AS h_registration_id,h.round_no AS h_round,
              h.version_after AS h_version,h.action,h.from_state,h.to_state,h.reason AS h_reason,
              h.occurred_at,h.operator_user_id,h.executor_type,h.trigger_source,
              r.event_id AS r_event_id,r.user_id AS r_user_id
            FROM registration_cancellation_request c
            LEFT JOIN registration_history h ON h.history_id=c.cancel_history_id
            LEFT JOIN registration_current r ON r.registration_id=c.registration_id
            WHERE c.user_id=? AND c.request_id=?
            """,(rs,n)-> {
                long before=rs.getLong("expected_version"),after=rs.getLong("cancelled_version");
                Instant completed=rs.getObject("completed_at",LocalDateTime.class).toInstant(ZoneOffset.UTC);
                var historyTime=rs.getObject("occurred_at",LocalDateTime.class);
                String from=rs.getString("from_state");
                if(rs.getLong("user_id")!=userId || rs.getLong("registration_id")!=rs.getLong("h_registration_id")
                        || rs.getLong("event_id")!=rs.getLong("r_event_id") || userId!=rs.getLong("r_user_id")
                        || rs.getLong("expected_round")!=rs.getLong("h_round")
                        || before<=0 || before==Long.MAX_VALUE || after!=before+1 || after!=rs.getLong("h_version")
                        || !"STUDENT_CANCEL".equals(rs.getString("action")) || !"CANCELLED".equals(rs.getString("to_state"))
                        || !Set.of("EFFECTIVE","PROMOTED","WAITLISTED").contains(from==null?"":from)
                        || !Objects.equals(rs.getString("reason_normalized"),rs.getString("h_reason"))
                        || historyTime==null || !completed.equals(historyTime.toInstant(ZoneOffset.UTC))
                        || !Objects.equals(rs.getObject("operator_user_id",Long.class),userId)
                        || rs.getString("executor_type")!=null || rs.getString("trigger_source")!=null)
                    throw new IllegalStateException("Cancellation receipt integrity failure");
                return new Receipt(userId,rs.getLong("event_id"),requestId,rs.getLong("registration_id"),rs.getLong("expected_round"),
                    before,after,rs.getString("reason_normalized"),completed,from);
            },userId,JdbcRegistrationRepository.requestBytes(requestId)).stream().findFirst();
    }
    public void cancel(CurrentRegistration previous,long userId,long eventId) {
        if(!Set.of("EFFECTIVE","PROMOTED","WAITLISTED").contains(previous.state().name()))
            throw new IllegalArgumentException("Not a participating registration");
        long next=Math.addExact(previous.version(),1);
        if(jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=? WHERE registration_id=? AND user_id=? AND event_id=? AND round_no=? AND version_no=? AND state=?",
                next,previous.id(),userId,eventId,previous.round(),previous.version(),previous.state().name())!=1)
            throw new IllegalStateException("Cancellation current update conflict");
    }
    public long appendHistory(CurrentRegistration previous,long userId,String reason,Instant now) {
        KeyHolder keys=new GeneratedKeyHolder();
        jdbc.update(connection->{
            var p=connection.prepareStatement("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason,executor_type,trigger_source) VALUES (?,?,?,'STUDENT_CANCEL',?,'CANCELLED',?,?,?,?,NULL,NULL)",Statement.RETURN_GENERATED_KEYS);
            p.setLong(1,previous.id());p.setLong(2,previous.round());p.setLong(3,Math.addExact(previous.version(),1));
            p.setString(4,previous.state().name());p.setObject(5,LocalDateTime.ofInstant(now,ZoneOffset.UTC));p.setLong(6,userId);
            if(previous.waitOrder()==null)p.setNull(7,Types.BIGINT);else p.setLong(7,previous.waitOrder());
            p.setString(8,reason);return p;
        },keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }
    private void save(String requestId,Receipt r,long historyId) {
        if(jdbc.update("INSERT INTO registration_cancellation_request(user_id,request_id,event_id,registration_id,expected_round,expected_version,reason_normalized,cancelled_version,cancel_history_id,completed_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                r.userId(),JdbcRegistrationRepository.requestBytes(requestId),r.eventId(),r.registrationId(),r.round(),r.versionBefore(),r.reason(),r.versionAfter(),historyId,LocalDateTime.ofInstant(r.completedAt(),ZoneOffset.UTC))!=1)
            throw new IllegalStateException("Cancellation receipt insert failure");
    }
    public Receipt cancel(long userId,long eventId,CurrentRegistration current,String requestId,String reason,Instant now) {
        cancel(current,userId,eventId);
        long historyId=appendHistory(current,userId,reason,now);
        Receipt receipt=new Receipt(userId,eventId,requestId,current.id(),current.round(),current.version(),
                Math.addExact(current.version(),1),reason,now,current.state().name());
        save(requestId,receipt,historyId);
        return receipt;
    }}
