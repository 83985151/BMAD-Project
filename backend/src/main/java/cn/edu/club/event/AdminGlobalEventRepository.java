package cn.edu.club.event;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminGlobalEventRepository {
    private final JdbcTemplate jdbc;

    public AdminGlobalEventRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Row(long eventId, long clubId, String clubName, String clubStatus, String title,
                      Instant startsAt, Instant deadline, String location, int capacity, Instant createdAt,
                      String lifecycle, boolean registrationClosed, String content, String publicCancellationReason) {}

    public List<Row> find(String keywordPattern, Long clubId, String lifecycle, Boolean registrationClosed, long afterId) {
        var sql = new StringBuilder("""
            SELECT e.event_id,e.club_id,c.name club_name,c.status club_status,e.title,e.starts_at,e.deadline,
                   e.location,e.capacity,e.created_at,e.lifecycle,e.registration_closed,e.content,e.public_cancellation_reason
            FROM club_event e JOIN club c ON c.club_id=e.club_id WHERE e.event_id>?
            """);
        var args = new ArrayList<Object>();
        args.add(afterId);
        if (keywordPattern != null) {
            sql.append(" AND (e.title COLLATE utf8mb4_0900_as_ci LIKE ? ESCAPE '!' OR c.name COLLATE utf8mb4_0900_as_ci LIKE ? ESCAPE '!')");
            args.add(keywordPattern); args.add(keywordPattern);
        }
        if (clubId != null) { sql.append(" AND e.club_id=?"); args.add(clubId); }
        if (lifecycle != null) { sql.append(" AND BINARY e.lifecycle=BINARY ?"); args.add(lifecycle); }
        if (registrationClosed != null) { sql.append(" AND e.registration_closed=?"); args.add(registrationClosed); }
        sql.append(" ORDER BY e.event_id ASC LIMIT 100");
        return jdbc.query(sql.toString(), this::map, args.toArray());
    }

    public Optional<Row> findDetail(long eventId) {
        return jdbc.query("""
            SELECT e.event_id,e.club_id,c.name club_name,c.status club_status,e.title,e.starts_at,e.deadline,
                   e.location,e.capacity,e.created_at,e.lifecycle,e.registration_closed,e.content,e.public_cancellation_reason
            FROM club_event e JOIN club c ON c.club_id=e.club_id WHERE e.event_id=?
            """, this::map, eventId).stream().findFirst();
    }

    private Row map(ResultSet rs, int index) throws SQLException {
        return new Row(rs.getLong("event_id"), rs.getLong("club_id"), rs.getString("club_name"),
            rs.getString("club_status"), rs.getString("title"), instant(rs, "starts_at"), instant(rs, "deadline"),
            rs.getString("location"), rs.getInt("capacity"), instant(rs, "created_at"), rs.getString("lifecycle"),
            rs.getBoolean("registration_closed"), rs.getString("content"), rs.getString("public_cancellation_reason"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        LocalDateTime value = rs.getObject(column, LocalDateTime.class);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
