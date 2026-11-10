package cn.edu.club.account;

import static org.junit.jupiter.api.Assertions.*;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.*;
import cn.edu.club.security.*;
import static org.mockito.Mockito.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named="ACCOUNT_DATABASE_MYSQL_TEST", matches="true")
class AccountDatabaseMySqlTest {
    static JdbcTemplate jdbc;
    static Flyway flyway;
    static DevelopmentAccounts accounts;
    static DriverManagerDataSource dataSource;
    static DataSourceTransactionManager transactionManager;
    static final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    String student, manager, admin;

    @BeforeAll static void migrate() {
        String url = System.getenv("ACCOUNT_DATABASE_TEST_URL");
        if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_login_db_[0-9a-f]{12}\\?.*")) {
            throw new IllegalArgumentException("仅允许本机隔离账号测试库");
        }
        dataSource = new DriverManagerDataSource(url,
            System.getenv("ACCOUNT_DATABASE_TEST_USER"),System.getenv("ACCOUNT_DATABASE_TEST_PASSWORD"));
        transactionManager = new DataSourceTransactionManager(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        assertTrue(jdbc.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        Flyway.configure().dataSource(dataSource).target("1").load().migrate();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='app_user'", Integer.class));
        flyway = Flyway.configure().dataSource(dataSource).target("3").load();
        flyway.migrate();
        accounts = new DevelopmentAccounts(jdbc, new TransactionTemplate(transactionManager));
    }

    @BeforeEach void clearAndChoosePrivatePasswords() {
        jdbc.update("DELETE FROM app_user");
        student=password(); manager=password(); admin=password();
    }

    static String password() {
        byte[] bytes=new byte[24]; new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    void seed() { accounts.initialize(student,manager,admin); }
    String hash(String username) { return jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username=?",String.class,username); }

    @Test void migratesFromV1AndRerunsWithoutSeedingAccounts() {
        assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM app_role",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM app_user",Integer.class));
        assertEquals(0,flyway.migrate().migrationsExecuted);
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=true AND version IN ('1','2')",Integer.class));
        flyway.validate();
    }

    @Test void initializesThreeRolesWithOnlyBcryptHashes() {
        seed();
        assertEquals(List.of("ADMIN","CLUB_MANAGER","STUDENT"),jdbc.queryForList("SELECT role_code FROM app_user ORDER BY role_code",String.class));
        assertTrue(encoder.matches(student,hash("dev_student")));
        assertTrue(encoder.matches(manager,hash("dev_manager")));
        assertTrue(encoder.matches(admin,hash("dev_admin")));
        assertFalse(encoder.matches(password(),hash("dev_student")));
        assertTrue(jdbc.queryForList("SELECT user_id FROM app_user",Long.class).stream().allMatch(id -> id>0));
    }

    @Test void usernameIsCaseInsensitiveUniqueButAccentSensitive() {
        seed();
        String digest=hash("dev_student");
        assertThrows(DataIntegrityViolationException.class,()->jdbc.update(
            "INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,?)","DEV_STUDENT",digest,"STUDENT"));
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,?)","dév_student",digest,"STUDENT");
        assertEquals(4,jdbc.queryForObject("SELECT COUNT(*) FROM app_user",Integer.class));
    }

    @Test void databaseRejectsInvalidRoleStatusEmptyUsernameAndPlaintext() {
        seed();
        String digest=hash("dev_student");
        assertThrows(DataIntegrityViolationException.class,()->jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('invalid_role',?,'ROOT')",digest));
        expectCheckViolation(()->jdbc.update("UPDATE app_user SET account_status='UNKNOWN' WHERE username='dev_student'"));
        expectCheckViolation(()->jdbc.update("UPDATE app_user SET account_status='ACTIVE ' WHERE username='dev_student'"));
        expectCheckViolation(()->jdbc.update("UPDATE app_user SET role_code='STUDENT ' WHERE username='dev_student'"));
        expectCheckViolation(()->jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (' ',?,'STUDENT')",digest));
        expectCheckViolation(()->jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('plain_account','not-a-password-hash','STUDENT')"));
    }

    static void expectCheckViolation(Runnable operation) {
        DataAccessException failure=assertThrows(DataAccessException.class,operation::run);
        assertTrue(failure.getRootCause() instanceof java.sql.SQLException);
        assertEquals(3819,((java.sql.SQLException)failure.getRootCause()).getErrorCode());
    }

    @Test void repeatInitializationPreservesIdsHashesAndTimestamps() {
        seed();
        List<Map<String,Object>> before=jdbc.queryForList("SELECT * FROM app_user ORDER BY user_id");
        seed();
        assertTrue(before.equals(jdbc.queryForList("SELECT * FROM app_user ORDER BY user_id")),"重复初始化不更新已有数据");
    }

    @Test void refusesPasswordMismatchWithoutResettingExistingAccounts() {
        seed();
        String before=hash("dev_student");
        assertThrows(IllegalStateException.class,()->accounts.initialize(password(),manager,admin));
        assertTrue(before.equals(hash("dev_student")));
    }

    @Test void refusesRoleConflictAndRollsBackEarlierNewInsert() {
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('dev_manager',?,'STUDENT')",encoder.encode(manager));
        assertThrows(IllegalStateException.class,this::seed);
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM app_user",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE username='dev_student'",Integer.class));
    }

    @Test void doesNotReactivateDisabledAccountsAndRejectsInvalidPasswords() {
        seed();
        jdbc.update("UPDATE app_user SET account_status='DISABLED' WHERE username='dev_student'");
        assertThrows(IllegalStateException.class,this::seed);
        assertEquals("DISABLED",jdbc.queryForObject("SELECT account_status FROM app_user WHERE username='dev_student'",String.class));
        assertThrows(IllegalArgumentException.class,()->accounts.initialize("short",manager,admin));
        assertThrows(IllegalArgumentException.class,()->accounts.initialize("长".repeat(25),manager,admin));
    }

    @Test void defaultTimestampsRemainUtcUnderNonUtcDatabaseSession() {
        String digest=encoder.encode(student);
        jdbc.execute((ConnectionCallback<Void>)connection -> {
            try(var statement=connection.createStatement()) { statement.execute("SET SESSION time_zone='+08:00'"); }
            try(var statement=connection.prepareStatement("INSERT INTO app_user(username,password_hash,role_code) VALUES ('utc_account',?,'STUDENT')")) {
                statement.setString(1,digest); statement.executeUpdate();
            }
            try(var statement=connection.createStatement();var rs=statement.executeQuery("SELECT created_at,updated_at,UTC_TIMESTAMP(3) FROM app_user WHERE username='utc_account'")) {
                assertTrue(rs.next());
                LocalDateTime created=rs.getObject(1,LocalDateTime.class);
                LocalDateTime utc=rs.getObject(3,LocalDateTime.class);
                assertTrue(Math.abs(created.toInstant(ZoneOffset.UTC).toEpochMilli()-utc.toInstant(ZoneOffset.UTC).toEpochMilli())<5000);
                assertEquals(created,rs.getObject(2,LocalDateTime.class));
            }
            return null;
        });
    }

    @Test void concurrentAdministratorsCannotDisableEveryAdministrator() throws Exception {
        seed();
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('second_admin',?,'ADMIN')", encoder.encode(password()));
        long first = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='dev_admin'", Long.class);
        long second = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='second_admin'", Long.class);
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> firstAttempt = executor.submit(() -> disableAsOtherAdministrator(first, second, barrier));
            Future<?> secondAttempt = executor.submit(() -> disableAsOtherAdministrator(second, first, barrier));
            awaitAttempt(firstAttempt);
            awaitAttempt(secondAttempt);
        } finally {
            executor.shutdownNow();
        }
        assertTrue(jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE role_code='ADMIN' AND account_status='ACTIVE'", Integer.class) >= 1);
    }

    private static void disableAsOtherAdministrator(long targetId, long actorId, CyclicBarrier barrier) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            try { barrier.await(10, TimeUnit.SECONDS); }
            catch (Exception ex) { throw new IllegalStateException(ex); }
            AccessAuthorizer access = mock(AccessAuthorizer.class);
            when(access.requireRole(UserRole.ADMIN)).thenReturn(new CurrentUser(actorId, "admin", UserRole.ADMIN, AccountStatus.ACTIVE));
            new AccountAdministrationService(new AccountRepository(new JdbcTemplate(dataSource)), access,
                    mock(SessionRevocationService.class)).changeStatus(targetId, "DISABLED");
        });
    }

    private static void awaitAttempt(Future<?> attempt) throws Exception {
        try { attempt.get(20, TimeUnit.SECONDS); }
        catch (ExecutionException expectedConflictOrDeadlock) {
            assertNotNull(expectedConflictOrDeadlock.getCause());
        }
    }
}
