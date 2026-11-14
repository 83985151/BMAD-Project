package cn.edu.club.registration.persistence;

import cn.edu.club.registration.domain.RegistrationFacts.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.support.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

/** C 的 V4 数据访问；只能加入既有业务事务，不拥有活动状态写入权。 */
@Repository
@Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
public class JdbcRegistrationRepository {
    protected final JdbcTemplate jdbc;
    public JdbcRegistrationRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<CurrentRegistration> current(long userId, long eventId) {
        return jdbc.query("SELECT * FROM registration_current WHERE user_id=? AND event_id=?",
            (rs,n) -> mapCurrent(rs), userId,eventId).stream().findFirst();
    }
    public Optional<CreationIntent> request(long userId,long eventId,String requestId) {
        return jdbc.query("SELECT * FROM registration_request WHERE user_id=? AND event_id=? AND action='REGISTER' AND request_id=?",
            (rs,n) -> mapIntent(rs),userId,eventId,requestBytes(requestId)).stream().findFirst();
    }
    public CreationIntent creation(long registrationId,long round) {
        return jdbc.queryForObject("SELECT * FROM registration_request WHERE registration_id=? AND success_round=?",
            (rs,n) -> mapIntent(rs),registrationId,round);
    }
    public int occupied(long eventId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE event_id=? AND state IN ('EFFECTIVE','PROMOTED')",Integer.class,eventId);
    }
    public long nextWaitSequence(long eventId) {
        // 调用方必须先持有同活动锁；不回收历史序号，事务失败一起回滚。
        jdbc.update("INSERT INTO registration_queue(event_id,last_seq) VALUES (?,0) ON DUPLICATE KEY UPDATE event_id=event_id",eventId);
        long previous=jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=? FOR UPDATE",Long.class,eventId);
        long next=Math.addExact(previous,1);
        if(jdbc.update("UPDATE registration_queue SET last_seq=? WHERE event_id=? AND last_seq=?",next,eventId,previous)!=1)
            throw new IllegalStateException("候补游标更新不一致");
        return next;
    }
    public CurrentRegistration insertFirst(long userId,long eventId,ParticipationState state,Instant now,Long waitSeq) {
        KeyHolder keys=new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement p=connection.prepareStatement("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,1,1,?,?,?)",Statement.RETURN_GENERATED_KEYS);
            p.setLong(1,eventId);p.setLong(2,userId);p.setString(3,state.name());
            p.setObject(4,LocalDateTime.ofInstant(now,ZoneOffset.UTC));
            if(waitSeq==null)p.setNull(5,Types.BIGINT);else p.setLong(5,waitSeq);
            return p;
        },keys);
        return new CurrentRegistration(Objects.requireNonNull(keys.getKey()).longValue(),1,1,state,now,waitSeq);
    }
    public void appendCreationHistory(CurrentRegistration current,long userId) {
        jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq) VALUES (?,1,1,'REGISTER',NULL,?,?,?,?)",
            current.id(),current.state().name(),LocalDateTime.ofInstant(current.registeredAt(),ZoneOffset.UTC),userId,current.waitOrder());
    }
    public void saveFirstIntent(CurrentRegistration current,long userId,long eventId,Request request) {
        jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) VALUES (?,?,'REGISTER',?,'FIRST','ABSENT',?,1,?)",
            userId,eventId,requestBytes(request.requestId()),current.id(),LocalDateTime.ofInstant(current.registeredAt(),ZoneOffset.UTC));
    }
    public CurrentRegistration updateForReapply(CurrentRegistration previous,long userId,long eventId,ParticipationState state,Instant now,Long waitSeq) {
        if(previous.state()!=ParticipationState.CANCELLED || (state!=ParticipationState.EFFECTIVE && state!=ParticipationState.WAITLISTED))
            throw new IllegalArgumentException("仅主动取消态允许重报");
        long round=Math.addExact(previous.round(),1),version=Math.addExact(previous.version(),1);
        int changed=jdbc.update("UPDATE registration_current SET round_no=?,version_no=?,state=?,registered_at=?,wait_seq=? WHERE registration_id=? AND event_id=? AND user_id=? AND state='CANCELLED' AND round_no=? AND version_no=?",
            round,version,state.name(),LocalDateTime.ofInstant(now,ZoneOffset.UTC),waitSeq,previous.id(),eventId,userId,previous.round(),previous.version());
        if(changed!=1)throw new IllegalStateException("重报前置记录已改变");
        return new CurrentRegistration(previous.id(),round,version,state,now,waitSeq);
    }
    public void appendReapplyHistory(CurrentRegistration current,long userId) {
        int changed=jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq) VALUES (?,?,?,'REAPPLY','CANCELLED',?,?,?,?)",
            current.id(),current.round(),current.version(),current.state().name(),LocalDateTime.ofInstant(current.registeredAt(),ZoneOffset.UTC),userId,current.waitOrder());
        if(changed!=1)throw new IllegalStateException("重报历史写入不一致");
    }
    public void saveReapplyIntent(CurrentRegistration current,long userId,long eventId,Request request) {
        if(request.preconditions().state()!=ExpectedState.CANCELLED)throw new IllegalArgumentException("重报来源必须主动取消");
        int changed=jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at) VALUES (?,?,'REGISTER',?,'REAPPLY','CANCELLED',?,?,?,?,?)",
            userId,eventId,requestBytes(request.requestId()),request.preconditions().round(),request.preconditions().version(),current.id(),current.round(),LocalDateTime.ofInstant(current.registeredAt(),ZoneOffset.UTC));
        if(changed!=1)throw new IllegalStateException("重报意图写入不一致");
    }
    public static byte[] requestBytes(String id) {
        Objects.requireNonNull(id,"requestId");
        byte[] bytes=id.getBytes(StandardCharsets.UTF_8);
        // 拒绝不合法代理字符，不能用替换字符把两个标识映射到同一请求。
        if(id.isBlank() || bytes.length>128 || !new String(bytes,StandardCharsets.UTF_8).equals(id))
            throw new IllegalArgumentException("requestId必须为非空且可精确UTF-8编码的1～128字节标识");
        return bytes;
    }
    private static CurrentRegistration mapCurrent(ResultSet rs)throws SQLException {
        return new CurrentRegistration(rs.getLong("registration_id"),rs.getLong("round_no"),rs.getLong("version_no"),
            ParticipationState.valueOf(rs.getString("state")),rs.getObject("registered_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getObject("wait_seq",Long.class));
    }
    private static CreationIntent mapIntent(ResultSet rs)throws SQLException {
        Preconditions conditions=new Preconditions(ExpectedState.valueOf(rs.getString("expected_state")),
            rs.getObject("expected_round",Long.class),rs.getObject("expected_version",Long.class));
        return new CreationIntent(new String(rs.getBytes("request_id"),StandardCharsets.UTF_8),conditions,rs.getLong("registration_id"),rs.getLong("success_round"));
    }
}
