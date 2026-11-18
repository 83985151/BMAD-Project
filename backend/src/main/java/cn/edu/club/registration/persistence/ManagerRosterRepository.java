package cn.edu.club.registration.persistence;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(propagation=Propagation.MANDATORY)
public class ManagerRosterRepository {
    private final JdbcTemplate jdbc;
    public ManagerRosterRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<Map<String,Object>> activity(long event,long club) {
        return jdbc.queryForList("SELECT event_id,title,lifecycle,registration_closed,capacity,CASE WHEN lifecycle='CANCELLED' THEN public_cancellation_reason ELSE NULL END public_reason FROM club_event WHERE event_id=? AND club_id=?",event,club);
    }
    private static final String FROM=" FROM registration_current c JOIN club_event e ON e.event_id=c.event_id JOIN app_user u ON u.user_id=c.user_id ";
    private static final String SCOPE=" WHERE e.event_id=? AND e.club_id=? ";
    private static String state(String view) { return " AND e.lifecycle<>'CANCELLED' AND c.state "+(view.equals("EFFECTIVE")?"IN ('EFFECTIVE','PROMOTED')":"='WAITLISTED'"); }
    public long count(long event,long club,String view) {
        return jdbc.queryForObject("SELECT COUNT(*)"+(view.equals("HISTORY")?" FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id JOIN club_event e ON e.event_id=c.event_id ":FROM)+SCOPE+(view.equals("HISTORY")?"":state(view)),Long.class,event,club);
    }
    public List<Map<String,Object>> current(long event,long club,String view,int size,int offset) {
        return currentRows(event,club,view," LIMIT ? OFFSET ?",event,club,size,offset);
    }
    public List<Map<String,Object>> allCurrent(long event,long club,String view) {
        return currentRows(event,club,view,"",event,club);
    }
    private List<Map<String,Object>> currentRows(long event,long club,String view,String suffix,Object... args) {
        return jdbc.queryForList("SELECT c.registration_id,u.username,c.round_no,c.state,c.registered_at,CASE WHEN c.state='WAITLISTED' THEN (SELECT COUNT(*) FROM registration_current w WHERE w.event_id=c.event_id AND w.state='WAITLISTED' AND w.wait_seq<=c.wait_seq) ELSE NULL END position_now"+FROM+SCOPE+state(view)+" ORDER BY "+(view.equals("EFFECTIVE")?"c.registered_at":"c.wait_seq")+" ASC,c.registration_id ASC"+suffix,args);
    }
    public List<Map<String,Object>> history(long event,long club,int size,int offset) {
        return historyRows(" LIMIT ? OFFSET ?",event,club,size,offset);
    }
    public List<Map<String,Object>> allHistory(long event,long club) { return historyRows("",event,club); }
    private List<Map<String,Object>> historyRows(String suffix,Object... args) {
        return jdbc.queryForList("SELECT h.history_id,h.registration_id,u.username,h.round_no,h.version_after,h.action,h.from_state,h.to_state,h.occurred_at,(SELECT MIN(s.occurred_at) FROM registration_history s WHERE s.registration_id=h.registration_id AND s.round_no=h.round_no AND s.action IN ('REGISTER','REAPPLY')) round_registered_at,(h.round_no=c.round_no) latest_round,CASE WHEN h.action='EVENT_CANCEL' THEN h.reason ELSE NULL END activity_reason FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id JOIN club_event e ON e.event_id=c.event_id JOIN app_user u ON u.user_id=c.user_id"+SCOPE+" ORDER BY h.history_id DESC"+suffix,args);
    }
}
