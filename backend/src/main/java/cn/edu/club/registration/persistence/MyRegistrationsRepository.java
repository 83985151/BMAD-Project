package cn.edu.club.registration.persistence;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 本人限定只读查询；调用方须提供同一REPEATABLE_READ事务。 */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class MyRegistrationsRepository {
    private final JdbcTemplate jdbc;
    public MyRegistrationsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String STATE = "CASE WHEN e.lifecycle='CANCELLED' AND c.state IN ('EFFECTIVE','PROMOTED','WAITLISTED') THEN 'EVENT_INVALIDATED' ELSE c.state END";
    private static final String FROM = " FROM registration_current c JOIN club_event e ON e.event_id=c.event_id JOIN club b ON b.club_id=e.club_id ";
    private static final String SELECT = "SELECT c.registration_id,c.event_id,c.round_no,c.version_no,c.registered_at," + STATE + " AS visible_state,e.title,e.location,e.starts_at,e.deadline,e.lifecycle,e.registration_closed,b.name AS club_name,CASE WHEN e.lifecycle='CANCELLED' THEN e.public_cancellation_reason ELSE NULL END AS public_reason,CASE WHEN e.lifecycle<>'CANCELLED' AND c.state='WAITLISTED' THEN (SELECT COUNT(*) FROM registration_current w WHERE w.event_id=c.event_id AND w.state='WAITLISTED' AND w.wait_seq<=c.wait_seq) ELSE NULL END AS position_now";
    public long count(long userId, String state) {
        return jdbc.queryForObject("SELECT COUNT(*)" + FROM + "WHERE c.user_id=?" + (state == null ? "" : " AND " + STATE + "=?"), Long.class, state == null ? new Object[]{userId} : new Object[]{userId,state});
    }
    public List<Map<String,Object>> list(long userId, String state, int size, int offset) {
        return jdbc.queryForList(SELECT + FROM + "WHERE c.user_id=?" + (state == null ? "" : " AND " + STATE + "=?") + " ORDER BY c.registered_at DESC,c.registration_id DESC LIMIT ? OFFSET ?", state == null ? new Object[]{userId,size,offset} : new Object[]{userId,state,size,offset});
    }
    public List<Map<String,Object>> current(long userId, long registrationId) {
        return jdbc.queryForList(SELECT + FROM + "WHERE c.user_id=? AND c.registration_id=?", userId,registrationId);
    }
    public long historyCount(long userId, long registrationId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id WHERE c.user_id=? AND c.registration_id=?", Long.class,userId,registrationId);
    }
    public List<Map<String,Object>> history(long userId, long registrationId, int size, int offset) {
        return jdbc.queryForList("SELECT h.history_id,h.round_no,h.version_after,h.action,h.from_state,h.to_state,h.occurred_at,CASE WHEN h.action='EVENT_CANCEL' THEN h.reason ELSE NULL END AS activity_reason,CASE WHEN h.action='STUDENT_CANCEL' THEN h.reason ELSE NULL END AS own_reason FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id WHERE c.user_id=? AND c.registration_id=? ORDER BY h.round_no DESC,h.history_id DESC LIMIT ? OFFSET ?",userId,registrationId,size,offset);
    }
}
