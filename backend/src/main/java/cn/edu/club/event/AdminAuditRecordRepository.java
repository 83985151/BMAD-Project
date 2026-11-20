package cn.edu.club.event;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminAuditRecordRepository {
    private final JdbcTemplate jdbc;
    public AdminAuditRecordRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Cursor(Instant occurredAt, int sourceRank, long sourceRecordId) {}
    public record Row(String sourceType, int sourceRank, long sourceRecordId, long eventId, String title,
                      long clubId, String clubName, String action, long actorUserId, String actorUsername,
                      Instant occurredAt, String reason) {}

    public List<Row> find(Long eventId, String action, Long actorUserId, Instant from, Instant to, Cursor after) {
        StringBuilder sql = new StringBuilder("""
            SELECT q.source_type,q.source_rank,q.source_record_id,q.event_id,e.title,e.club_id,c.name club_name,
                   q.action,q.actor_user_id,u.username actor_username,q.occurred_at,q.reason
            FROM (
              SELECT 'REVIEW' source_type,0 source_rank,h.review_id source_record_id,h.event_id,h.action,
                     h.actor_user_id,h.reviewed_at occurred_at,h.opinion reason FROM event_review_history h
              UNION ALL
              SELECT 'CANCELLATION',1,h.cancellation_id,h.event_id,h.action,h.actor_user_id,
                     h.cancelled_at,h.public_reason FROM event_cancellation_history h
            ) q JOIN club_event e ON e.event_id=q.event_id JOIN club c ON c.club_id=e.club_id
                JOIN app_user u ON u.user_id=q.actor_user_id WHERE 1=1
            """);
        List<Object> args = new ArrayList<>();
        if (eventId != null) { sql.append(" AND q.event_id=?"); args.add(eventId); }
        if (action != null) { sql.append(" AND BINARY q.action=BINARY ?"); args.add(action); }
        if (actorUserId != null) { sql.append(" AND q.actor_user_id=?"); args.add(actorUserId); }
        if (from != null) { sql.append(" AND q.occurred_at>=?"); args.add(timestamp(from)); }
        if (to != null) { sql.append(" AND q.occurred_at<?"); args.add(timestamp(to)); }
        if (after != null) {
            sql.append(" AND (q.occurred_at<? OR (q.occurred_at=? AND q.source_rank<?) OR (q.occurred_at=? AND q.source_rank=? AND q.source_record_id<?))");
            var time = timestamp(after.occurredAt());
            args.add(time); args.add(time); args.add(after.sourceRank()); args.add(time); args.add(after.sourceRank()); args.add(after.sourceRecordId());
        }
        sql.append(" ORDER BY q.occurred_at DESC,q.source_rank DESC,q.source_record_id DESC LIMIT 51");
        return jdbc.query(sql.toString(), this::map, args.toArray());
    }

    public Optional<Row> findDetail(String sourceType, long sourceRecordId) {
        String table = sourceType.equals("REVIEW") ? "event_review_history" : "event_cancellation_history";
        String id = sourceType.equals("REVIEW") ? "review_id" : "cancellation_id";
        String time = sourceType.equals("REVIEW") ? "reviewed_at" : "cancelled_at";
        String reason = sourceType.equals("REVIEW") ? "opinion" : "public_reason";
        int rank = sourceType.equals("REVIEW") ? 0 : 1;
        String sql = "SELECT '" + sourceType + "' source_type," + rank + " source_rank,h." + id +
            " source_record_id,h.event_id,e.title,e.club_id,c.name club_name,h.action,h.actor_user_id," +
            "u.username actor_username,h." + time + " occurred_at,h." + reason + " reason FROM " + table +
            " h JOIN club_event e ON e.event_id=h.event_id JOIN club c ON c.club_id=e.club_id " +
            "JOIN app_user u ON u.user_id=h.actor_user_id WHERE h." + id + "=?";
        return jdbc.query(sql, this::map, sourceRecordId).stream().findFirst();
    }

    private Row map(ResultSet rs, int index) throws SQLException {
        return new Row(rs.getString("source_type"), rs.getInt("source_rank"), rs.getLong("source_record_id"),
            rs.getLong("event_id"), rs.getString("title"), rs.getLong("club_id"), rs.getString("club_name"),
            rs.getString("action"), rs.getLong("actor_user_id"), rs.getString("actor_username"),
            rs.getObject("occurred_at", LocalDateTime.class).toInstant(ZoneOffset.UTC), rs.getString("reason"));
    }

    private static LocalDateTime timestamp(Instant value) { return LocalDateTime.ofInstant(value, ZoneOffset.UTC); }
}
