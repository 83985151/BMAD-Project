package cn.edu.club.account;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 只能显式运行的本机开发 CLI；不启动 Spring Boot、HTTP 或 Session。 */
public final class InitializeDevelopmentAccounts {
    public static void main(String[] args) {
        try {
            if (!"true".equals(System.getenv("DEV_ACCOUNT_SETUP"))) {
                throw new IllegalArgumentException("只能通过开发初始化脚本运行");
            }
            String url = required("DB_URL");
            if (!url.matches("jdbc:mysql://(127\\.0\\.0\\.1|localhost):[0-9]+/[A-Za-z0-9_]+(\\?.*)?")) {
                throw new IllegalArgumentException("仅允许显式本机开发数据库");
            }
            DriverManagerDataSource ds = new DriverManagerDataSource(url, required("DB_USERNAME"), required("DB_PASSWORD"));
            Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
            new DevelopmentAccounts(new JdbcTemplate(ds), new TransactionTemplate(new DataSourceTransactionManager(ds)))
                .initialize(required("DEV_STUDENT_PASSWORD"), required("DEV_MANAGER_PASSWORD"), required("DEV_ADMIN_PASSWORD"));
            System.out.println("开发账号已准备：dev_student / dev_manager / dev_admin；密码未输出，登录功能仍由故事1.1接续。");
        } catch (Exception exception) {
            // 不将 JDBC/SQL、密码、摘要或环境变量放进终端和CI证据。
            System.err.println("开发账号初始化失败：检查本机连接、密码要求、V2和已有账号一致性；未覆盖已有账号。");
            System.exit(1);
        }
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("缺少必要配置");
        return value;
    }
}
