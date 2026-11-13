package cn.edu.club.event;

import java.time.*;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EventCancellationRepository {
    private final JdbcTemplate jdbc;
    private final EventCreationRepository events;
    public EventCancellationRepository(JdbcTemplate jdbc, EventCreationRepository events) { this.jdbc=jdbc; this.events=events; }
    public record Cancellation(String cancellationId, String eventId, String actorUserId,
                               Instant cancelledAt, String action, String publicReason, String snapshot) {}
    public Optional<Cancellation> latest(long id) {
        return jdbc.query("SELECT * FROM event_cancellation_history WHERE event_id=?", (rs,row)->
            new Cancellation(rs.getString("cancellation_id"),rs.getString("event_id"),rs.getString("actor_user_id"),
                rs.getObject("cancelled_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getString("action"),
                rs.getString("public_reason"),rs.getString("snapshot")),id).stream().findFirst();
    }
    public void cancel(long id, String reason) {
        events.requireWriteTransaction();
        if(jdbc.update("UPDATE club_event SET lifecycle='CANCELLED',public_cancellation_reason=? WHERE event_id=? AND lifecycle='PUBLISHED'",reason,id)!=1)
            throw new EventCancellationFailure("EVENT_CONFLICT","活动状态已改变，请核实最新结果。");
    }
    public void append(long id,long actor,Instant now,String reason,String snapshot) {
        events.requireWriteTransaction();
        jdbc.update("INSERT INTO event_cancellation_history(event_id,actor_user_id,cancelled_at,action,public_reason,snapshot) VALUES (?,?,?,'CANCEL',?,?)",
            id,actor,LocalDateTime.ofInstant(now,ZoneOffset.UTC),reason,snapshot);
    }
}
