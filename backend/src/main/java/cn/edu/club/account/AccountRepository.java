package cn.edu.club.account;

import java.util.Optional;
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

    public record AccountRecord(long userId, String username, String passwordHash,
                                String roleCode, String accountStatus) {}
}
