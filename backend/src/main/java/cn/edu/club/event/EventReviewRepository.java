package cn.edu.club.event;

import java.time.*;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EventReviewRepository {
    private final JdbcTemplate jdbc;
    public EventReviewRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    // IDs are strings on the wire, including values outside JavaScript's safe integer range.
    public record Review(String reviewId, String eventId, String actorUserId, Instant reviewedAt,
                         String action, String opinion, String snapshot) {}
    public List<Review> history(long eventId) {
        return jdbc.query("SELECT * FROM event_review_history WHERE event_id=? ORDER BY review_id", (rs,row) ->
            new Review(rs.getString("review_id"), rs.getString("event_id"), rs.getString("actor_user_id"),
                rs.getObject("reviewed_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getString("action"), rs.getString("opinion"), rs.getString("snapshot")), eventId);
    }
    public void append(long eventId, long actor, Instant now, String action, String opinion, String snapshot) {
        jdbc.update("INSERT INTO event_review_history(event_id,actor_user_id,reviewed_at,action,opinion,snapshot) VALUES (?,?,?,?,?,?)",
            eventId, actor, LocalDateTime.ofInstant(now,ZoneOffset.UTC), action, opinion, snapshot);
    }
    public void transition(long eventId, String lifecycle) {
        if (jdbc.update("UPDATE club_event SET lifecycle=? WHERE event_id=?", lifecycle, eventId) != 1)
            throw new IllegalStateException("Locked event disappeared");
    }
    public Optional<Review> latest(long eventId) {
        return jdbc.query("SELECT * FROM event_review_history WHERE event_id=? ORDER BY review_id DESC LIMIT 1", (rs,row) ->
            new Review(rs.getString("review_id"), rs.getString("event_id"), rs.getString("actor_user_id"),
                rs.getObject("reviewed_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getString("action"), rs.getString("opinion"), rs.getString("snapshot")), eventId).stream().findFirst();
    }
}
