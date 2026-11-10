package cn.edu.club.club;

import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ClubRepository {
    private final JdbcTemplate jdbc;
    public ClubRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Club(long clubId, String name, String description, String status) {}
    public record Manager(long userId, String username, String accountStatus, Long clubId) {}

    public List<Manager> managers() {
        return jdbc.query("SELECT u.user_id,u.username,u.account_status,o.club_id FROM app_user u LEFT JOIN club_organizer o ON o.user_id=u.user_id WHERE u.role_code='CLUB_MANAGER' ORDER BY u.user_id",
                (rs, row) -> new Manager(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getObject(4, Long.class)));
    }

    public record Membership(long userId, long clubId, String status) {}

    public List<Club> list() {
        return jdbc.query("SELECT club_id,name,description,status FROM club ORDER BY club_id",
                (rs, row) -> new Club(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    Optional<Club> find(long id, boolean lock) {
        return jdbc.query("SELECT club_id,name,description,status FROM club WHERE club_id=?" + (lock ? " FOR UPDATE" : ""),
                (rs, row) -> new Club(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)), id).stream().findFirst();
    }

    Optional<Club> findShared(long id) {
        return jdbc.query("SELECT club_id,name,description,status FROM club WHERE club_id=? FOR SHARE",
                (rs, row) -> new Club(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)), id).stream().findFirst();
    }

    Optional<Long> lockMembershipClubId(long userId) {
        return jdbc.query("SELECT club_id FROM club_organizer WHERE user_id=? FOR UPDATE",
                (rs, row) -> rs.getLong(1), userId).stream().findFirst();
    }

    long insert(String name, String description) {
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO club(name,description) VALUES (?,?)", Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, name);
            statement.setString(2, description);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    void update(long id, String name, String description) {
        jdbc.update("UPDATE club SET name=?,description=?,updated_at=UTC_TIMESTAMP(3) WHERE club_id=?", name, description, id);
    }

    void disable(long id) {
        jdbc.update("UPDATE club SET status='DISABLED',updated_at=UTC_TIMESTAMP(3) WHERE club_id=? AND status='ACTIVE'", id);
    }

    Optional<String> lockRole(long userId) {
        return jdbc.query("SELECT role_code FROM app_user WHERE user_id=? FOR UPDATE", (rs, row) -> rs.getString(1), userId)
                .stream().findFirst();
    }

    void assign(long userId, Long clubId) {
        if (clubId == null) {
            jdbc.update("DELETE FROM club_organizer WHERE user_id=?", userId);
        } else {
            jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (?,?) ON DUPLICATE KEY UPDATE club_id=?", userId, clubId, clubId);
        }
    }

    public Optional<Membership> findMembership(long userId) {
        return jdbc.query("SELECT o.user_id,c.club_id,c.status FROM club_organizer o JOIN club c ON c.club_id=o.club_id WHERE o.user_id=?",
                (rs, row) -> new Membership(rs.getLong(1), rs.getLong(2), rs.getString(3)), userId).stream().findFirst();
    }
}
