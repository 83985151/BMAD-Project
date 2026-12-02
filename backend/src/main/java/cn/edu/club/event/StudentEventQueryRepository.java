package cn.edu.club.event;

import java.time.*;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StudentEventQueryRepository {
    private final JdbcTemplate jdbc;
    public StudentEventQueryRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record Row(long eventId,String title,String clubName,Instant startsAt,String location,
                      Instant deadline,boolean registrationClosed,int capacity,long occupied,Instant registrationStartsAt) {
        public Row(long eventId,String title,String clubName,Instant startsAt,String location,Instant deadline,boolean registrationClosed,int capacity,long occupied) {
            this(eventId,title,clubName,startsAt,location,deadline,registrationClosed,capacity,occupied,null);
        }
    }
    public record DetailRow(long eventId,String title,String content,String clubName,Instant startsAt,String location,
                            Instant deadline,boolean registrationClosed,int capacity,long occupied,Instant registrationStartsAt) {
        public DetailRow(long eventId,String title,String content,String clubName,Instant startsAt,String location,Instant deadline,boolean registrationClosed,int capacity,long occupied) {
            this(eventId,title,content,clubName,startsAt,location,deadline,registrationClosed,capacity,occupied,null);
        }
    }

    public List<Row> find(String pattern,int size,long offset) {
        String filter = """
            FROM club_event e JOIN club c ON c.club_id=e.club_id
            LEFT JOIN registration_current r ON r.event_id=e.event_id AND r.state IN ('EFFECTIVE','PROMOTED')
            WHERE e.lifecycle='PUBLISHED' AND e.title IS NOT NULL AND e.location IS NOT NULL
              AND e.starts_at IS NOT NULL AND e.deadline IS NOT NULL
              AND (? IS NULL OR e.title COLLATE utf8mb4_0900_as_ci LIKE ? ESCAPE '!'
                   OR c.name COLLATE utf8mb4_0900_as_ci LIKE ? ESCAPE '!')
            """;
        return jdbc.query("SELECT e.event_id,e.title,c.name club_name,e.starts_at,e.location,e.deadline,e.registration_starts_at,e.registration_closed,e.capacity,COUNT(r.registration_id) occupied "
                +filter+" GROUP BY e.event_id,e.title,c.name,e.starts_at,e.location,e.deadline,e.registration_starts_at,e.registration_closed,e.capacity ORDER BY e.starts_at,e.event_id LIMIT ? OFFSET ?",
            (rs,n)->new Row(rs.getLong("event_id"),rs.getString("title"),rs.getString("club_name"),
                rs.getObject("starts_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getString("location"),rs.getObject("deadline",LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getBoolean("registration_closed"),rs.getInt("capacity"),rs.getLong("occupied"),instant(rs,"registration_starts_at")),
            pattern,pattern,pattern,size,offset);
    }
    public long count(String pattern) {
        return jdbc.queryForObject("""
            SELECT COUNT(*) FROM club_event e JOIN club c ON c.club_id=e.club_id
            WHERE e.lifecycle='PUBLISHED' AND e.title IS NOT NULL AND e.location IS NOT NULL
              AND e.starts_at IS NOT NULL AND e.deadline IS NOT NULL
              AND (? IS NULL OR e.title COLLATE utf8mb4_0900_as_ci LIKE ? ESCAPE '!'
                   OR c.name COLLATE utf8mb4_0900_as_ci LIKE ? ESCAPE '!')
            """,Long.class,pattern,pattern,pattern);
    }
    public Optional<DetailRow> findDetail(long eventId) {
        return jdbc.query("""
            SELECT e.event_id,e.title,e.content,c.name club_name,e.starts_at,e.location,e.deadline,e.registration_starts_at,
                   e.registration_closed,e.capacity,COUNT(r.registration_id) occupied
            FROM club_event e JOIN club c ON c.club_id=e.club_id
            LEFT JOIN registration_current r ON r.event_id=e.event_id AND r.state IN ('EFFECTIVE','PROMOTED')
            WHERE e.event_id=? AND e.lifecycle='PUBLISHED' AND e.title IS NOT NULL AND e.content IS NOT NULL
              AND e.location IS NOT NULL AND e.starts_at IS NOT NULL AND e.deadline IS NOT NULL
            GROUP BY e.event_id,e.title,e.content,c.name,e.starts_at,e.location,e.deadline,e.registration_starts_at,e.registration_closed,e.capacity
            """, (rs,n)->new DetailRow(rs.getLong("event_id"),rs.getString("title"),rs.getString("content"),
                rs.getString("club_name"),rs.getObject("starts_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getString("location"),rs.getObject("deadline",LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getBoolean("registration_closed"),rs.getInt("capacity"),rs.getLong("occupied"),instant(rs,"registration_starts_at")), eventId)
            .stream().findFirst();
    }
    private static Instant instant(java.sql.ResultSet rs,String column) throws java.sql.SQLException {
        LocalDateTime value=rs.getObject(column,LocalDateTime.class);
        return value==null?null:value.toInstant(ZoneOffset.UTC);
    }
}
