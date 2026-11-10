package cn.edu.club.account;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/** 显式开发工具使用，不注册为 Web 接口或应用启动任务。 */
public final class DevelopmentAccounts {
    private static final String[] ROLES = {"STUDENT", "CLUB_MANAGER", "ADMIN"};
    private static final String[] USERS = {"dev_student", "dev_manager", "dev_admin"};
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public DevelopmentAccounts(JdbcTemplate jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    public void initialize(String studentPassword, String managerPassword, String adminPassword) {
        String[] passwords = {studentPassword, managerPassword, adminPassword};
        for (String password : passwords) {
            if (password == null || password.codePointCount(0, password.length()) < 12
                    || password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalArgumentException("开发密码至少12个字符且UTF-8不超过72字节，不在错误中回显输入");
            }
        }
        transaction.executeWithoutResult(status -> {
            String[] roles = ROLES.clone();
            if (jdbc.queryForObject("SELECT COUNT(*) FROM app_role WHERE role_code='ORGANIZER'", Integer.class) == 1) roles[1] = "ORGANIZER";
            for (int i = 0; i < roles.length; i++) {
                // 固定顺序锁角色行，串行化并发执行的三账号初始化。
                jdbc.queryForObject("SELECT role_code FROM app_role WHERE role_code=? FOR UPDATE", String.class, roles[i]);
                List<String[]> existing = jdbc.query(
                    "SELECT role_code, account_status, password_hash FROM app_user WHERE username=? FOR UPDATE",
                    (rs, row) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3)}, USERS[i]);
                if (!existing.isEmpty()) {
                    String[] account = existing.get(0);
                    if (!roles[i].equals(account[0]) || !"ACTIVE".equals(account[1])
                            || !encoder.matches(passwords[i], account[2])) {
                        throw new IllegalStateException("已有开发账号不匹配，拒绝覆盖密码、角色或停用状态");
                    }
                    continue;
                }
                jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,?)",
                    USERS[i], encoder.encode(passwords[i]), roles[i]);
            }
        });
    }
}
