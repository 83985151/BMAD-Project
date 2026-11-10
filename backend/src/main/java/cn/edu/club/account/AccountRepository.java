package cn.edu.club.account;

import java.util.Optional;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {
    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<AccountRecord> findByUsername(String username) {
        return jdbc.query("SELECT user_id, username, password_hash, role_code, account_status "
                        + "FROM app_user WHERE username = ?",
                (rs, row) -> new AccountRecord(rs.getLong("user_id"), rs.getString("username"),
                        rs.getString("password_hash"), rs.getString("role_code"), rs.getString("account_status")),
                username).stream().findFirst();
    }

    public Optional<AccountRecord> findById(long userId) {
        return jdbc.query("SELECT user_id, username, password_hash, role_code, account_status FROM app_user WHERE user_id=? FOR UPDATE",
                (rs, row) -> new AccountRecord(rs.getLong("user_id"), rs.getString("username"), rs.getString("password_hash"), rs.getString("role_code"), rs.getString("account_status")), userId).stream().findFirst();
    }

    public List<AccountRecord> findAll() {
        return jdbc.query("SELECT user_id, username, password_hash, role_code, account_status FROM app_user ORDER BY user_id",
                (rs, row) -> new AccountRecord(rs.getLong("user_id"), rs.getString("username"), rs.getString("password_hash"), rs.getString("role_code"), rs.getString("account_status")));
    }

    public int lockAndCountActiveAdministrators() {
        return jdbc.query("SELECT user_id FROM app_user WHERE role_code='ADMIN' AND account_status='ACTIVE' FOR UPDATE", (rs, row) -> rs.getLong(1)).size();
    }

    public boolean isActive(long userId) {
        return Boolean.TRUE.equals(jdbc.query("SELECT account_status='ACTIVE' FROM app_user WHERE user_id=?", (rs, row) -> rs.getBoolean(1), userId).stream().findFirst().orElse(false));
    }

    public void updateStatus(long userId, String status) { jdbc.update("UPDATE app_user SET account_status=? WHERE user_id=?", status, userId); }

    public record AccountRecord(long userId, String username, String passwordHash,
                                String roleCode, String accountStatus) {}
}
