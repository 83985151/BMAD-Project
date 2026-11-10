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
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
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
            Future<Boolean> firstAttempt = executor.submit(() -> disableAsOtherAdministrator(first, second, barrier));
            Future<Boolean> secondAttempt = executor.submit(() -> disableAsOtherAdministrator(second, first, barrier));
            int successfulDisables = (awaitAttempt(firstAttempt) ? 1 : 0) + (awaitAttempt(secondAttempt) ? 1 : 0);
            assertTrue(successfulDisables >= 1, "至少一次停用必须提交成功");
        } finally {
            executor.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE role_code='ADMIN' AND account_status='ACTIVE'", Integer.class));
    }

    @Test void rollbackPreservesAccountAndRegisteredSession() {
        seed();
        long studentId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='dev_student'", Long.class);
        var registry = new org.springframework.security.core.session.SessionRegistryImpl();
        var sessionService = new SessionRevocationService(registry);
        sessionService.register("rollback-session", authenticatedStudent(studentId));
        AccessAuthorizer access = adminAccess();

        assertThrows(RollbackProbe.class, () -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            new AccountAdministrationService(new AccountRepository(new JdbcTemplate(dataSource)), access, sessionService)
                    .changeStatus(studentId, "DISABLED");
            throw new RollbackProbe();
        }));

        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT account_status FROM app_user WHERE user_id=?", String.class, studentId));
        assertNotNull(registry.getSessionInformation("rollback-session"));
        assertFalse(registry.getSessionInformation("rollback-session").isExpired());
    }

    @Test void disableCommitBetweenAuthenticationAndRegistrationLeavesNoUsableSession() throws Exception {
        seed();
        long studentId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='dev_student'", Long.class);
        var registry = new org.springframework.security.core.session.SessionRegistryImpl();
        var sessionService = new SessionRevocationService(registry);
        sessionService.register("old-session", authenticatedStudent(studentId));
        CountDownLatch credentialsAccepted = new CountDownLatch(1);
        CountDownLatch disableCommitted = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> login = executor.submit(() -> {
                AccountRepository repository = new AccountRepository(new JdbcTemplate(dataSource));
                assertEquals("ACTIVE", repository.findByUsername("dev_student").orElseThrow().accountStatus());
                credentialsAccepted.countDown();
                await(disableCommitted);
                sessionService.register("concurrent-login", authenticatedStudent(studentId));
                if (!repository.isActive(studentId)) sessionService.remove("concurrent-login");
            });
            Future<?> disable = executor.submit(() -> {
                await(credentialsAccepted);
                new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                        new AccountAdministrationService(new AccountRepository(new JdbcTemplate(dataSource)), adminAccess(), sessionService)
                                .changeStatus(studentId, "DISABLED"));
                disableCommitted.countDown();
            });
            disable.get(20, TimeUnit.SECONDS);
            login.get(20, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals("DISABLED", jdbc.queryForObject(
                "SELECT account_status FROM app_user WHERE user_id=?", String.class, studentId));
        assertTrue(registry.getSessionInformation("old-session").isExpired());
        assertNull(registry.getSessionInformation("concurrent-login"));
    }

    private static boolean disableAsOtherAdministrator(long targetId, long actorId, CyclicBarrier barrier) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            try { barrier.await(10, TimeUnit.SECONDS); }
            catch (Exception ex) { throw new IllegalStateException(ex); }
            AccessAuthorizer access = mock(AccessAuthorizer.class);
            when(access.requireRole(UserRole.ADMIN)).thenReturn(new CurrentUser(actorId, "admin", UserRole.ADMIN, AccountStatus.ACTIVE));
            new AccountAdministrationService(new AccountRepository(new JdbcTemplate(dataSource)), access,
                    mock(SessionRevocationService.class)).changeStatus(targetId, "DISABLED");
        });
        return true;
    }

    private static boolean awaitAttempt(Future<Boolean> attempt) throws Exception {
        try { return attempt.get(20, TimeUnit.SECONDS); }
        catch (ExecutionException expectedConflictOrDeadlock) {
            Throwable failure = expectedConflictOrDeadlock.getCause();
            assertTrue(isAllowedConcurrentAdminFailure(failure),
                    () -> "不允许的并发管理员异常: " + failure.getClass().getName());
            return false;
        }
    }

    private static boolean isAllowedConcurrentAdminFailure(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof AccountStatusException status && "LAST_ACTIVE_ADMIN".equals(status.getMessage())) return true;
            if (cause instanceof CannotAcquireLockException || cause instanceof DeadlockLoserDataAccessException) return true;
        }
        return false;
    }

    private static AccessAuthorizer adminAccess() {
        AccessAuthorizer access = mock(AccessAuthorizer.class);
        when(access.requireRole(UserRole.ADMIN)).thenReturn(new CurrentUser(999, "admin", UserRole.ADMIN, AccountStatus.ACTIVE));
        return access;
    }

    private static AuthenticatedUser authenticatedStudent(long userId) {
        return new AuthenticatedUser(userId, "dev_student", "secret", UserRole.STUDENT, AccountStatus.ACTIVE);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("并发测试等待超时");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private static final class RollbackProbe extends RuntimeException {}
}
