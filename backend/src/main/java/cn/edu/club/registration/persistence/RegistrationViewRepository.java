package cn.edu.club.registration.persistence;

import cn.edu.club.registration.application.RegistrationView;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class RegistrationViewRepository {
    private static final DateTimeFormatter MILLIS = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();
    private final JdbcTemplate jdbc;
    public RegistrationViewRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** 单语句一致快照，仅本人当前记录；GET不获取业务写锁或校验新增资格。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RegistrationView> find(long userId, long eventId) {
        return jdbc.query("""
            SELECT c.registration_id,c.event_id,c.round_no,c.version_no,c.registered_at,
                CASE WHEN e.lifecycle='CANCELLED' AND c.state IN ('EFFECTIVE','PROMOTED','WAITLISTED')
                     THEN 'EVENT_INVALIDATED' ELSE c.state END AS visible_state,
                CASE WHEN e.lifecycle<>'CANCELLED' AND c.state='WAITLISTED' THEN
                    (SELECT COUNT(*) FROM registration_current w WHERE w.event_id=c.event_id
                       AND w.state='WAITLISTED' AND w.wait_seq<=c.wait_seq) ELSE NULL END AS position_now,
                CASE WHEN e.lifecycle='CANCELLED' THEN e.public_cancellation_reason ELSE NULL END AS reason
            FROM registration_current c JOIN club_event e ON e.event_id=c.event_id
            WHERE c.user_id=? AND c.event_id=?
            """, (rs, n) -> new RegistrationView(rs.getString("registration_id"), rs.getString("event_id"),
                rs.getString("round_no"), rs.getString("version_no"), rs.getString("visible_state"),
                MILLIS.format(rs.getObject("registered_at", LocalDateTime.class).toInstant(ZoneOffset.UTC)),
                rs.getObject("position_now", Long.class), rs.getString("reason")), userId, eventId).stream().findFirst();
    }
}
