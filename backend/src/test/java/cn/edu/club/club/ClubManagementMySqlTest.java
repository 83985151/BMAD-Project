package cn.edu.club.club;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named="CLUB_MANAGEMENT_MYSQL_TEST", matches="true")
class ClubManagementMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc;
    static ClubService service;
    static TransactionTemplate transaction;
    static String legacyHash;
    static long legacyId;
    static long disabledId;
    static String legacyPassword;

    @Configuration @EnableTransactionManagement
    static class Config {
        @Bean DriverManagerDataSource dataSource() {
            return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),
                    System.getenv("CLUB_MANAGEMENT_TEST_USER"), System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));
        }
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds) { return new JdbcTemplate(ds); }
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean ClubRepository repository(JdbcTemplate jdbc) { return new ClubRepository(jdbc); }
        @Bean ClubService service(ClubRepository repository) { return new ClubService(repository); }
    }

    @BeforeAll static void migrate() {
        String url = System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))
            throw new IllegalArgumentException("仅允许本机隔离社团测试库");
        context = new AnnotationConfigApplicationContext(Config.class);
        jdbc = context.getBean(JdbcTemplate.class);
        var ds = context.getBean(DriverManagerDataSource.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        Flyway.configure().dataSource(ds).target("3").load().migrate();
        legacyPassword = java.util.UUID.randomUUID().toString();
        legacyHash = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(legacyPassword);
        // 验证初始化器在V1–V3正式链上的账号不变。
        new cn.edu.club.account.DevelopmentAccounts(jdbc,
                new TransactionTemplate(context.getBean(PlatformTransactionManager.class)))
                .initialize(java.util.UUID.randomUUID().toString(),java.util.UUID.randomUUID().toString(),java.util.UUID.randomUUID().toString());
        assertEquals("CLUB_MANAGER",jdbc.queryForObject("SELECT role_code FROM app_user WHERE username='dev_manager'",String.class));
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('legacy',?,'CLUB_MANAGER')", legacyHash);
        legacyId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='legacy'", Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code,account_status) VALUES ('legacy_disabled',?,'CLUB_MANAGER','DISABLED')",legacyHash);
        disabledId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='legacy_disabled'",Long.class);
        var pending=Flyway.configure().dataSource(ds).load();
        // 旧活动归属未映射时必须先拒绝，不静默领用同号社团，且不修改账号。
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES (42,'PUBLISHED','2030-01-01',10)");
        assertThrows(org.flywaydb.core.api.FlywayException.class,pending::migrate);
        assertEquals("CLUB_MANAGER",jdbc.queryForObject("SELECT role_code FROM app_user WHERE username='legacy'",String.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='club'",Integer.class));
        jdbc.update("DELETE FROM club_event");
        jdbc.execute("DROP TABLE club_migration_guard");
        pending.repair();
        // 仅此全新隔离库验证默认V1–V5完整迁移链，不触及长期开发库。
        pending.migrate();
        service = context.getBean(ClubService.class);
        transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    }

    @AfterAll static void close() { if (context != null) context.close(); }

    @BeforeEach void reset() {
        jdbc.update("DELETE FROM club_organizer");
        jdbc.update("DELETE FROM club_event");
        jdbc.update("DELETE FROM club");
        jdbc.update("DELETE FROM app_user WHERE username NOT IN ('legacy','legacy_disabled')");
    }

    long user(String name, String role) {
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,?)", name, legacyHash, role);
        return jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?", Long.class, name);
    }
    long club(String name) { return service.create(name, "简介").clubId(); }
    void code(String expected, Runnable operation) {
        assertEquals(expected, assertThrows(ClubFailure.class, operation::run).code());
    }

    @Test void migrationPreservesLegacyIdentityAndPassword() {
        assertEquals(legacyId, jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='legacy'", Long.class));
        assertEquals(legacyHash, jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username='legacy'", String.class));
        assertEquals("CLUB_MANAGER", jdbc.queryForObject("SELECT role_code FROM app_user WHERE username='legacy'", String.class));
        assertEquals("ACTIVE",jdbc.queryForObject("SELECT account_status FROM app_user WHERE username='legacy'",String.class));
        assertEquals(disabledId,jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='legacy_disabled'",Long.class));
        assertEquals(legacyHash,jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username='legacy_disabled'",String.class));
        assertEquals("CLUB_MANAGER",jdbc.queryForObject("SELECT role_code FROM app_user WHERE username='legacy_disabled'",String.class));
        assertEquals("DISABLED",jdbc.queryForObject("SELECT account_status FROM app_user WHERE username='legacy_disabled'",String.class));
        var identities=new cn.edu.club.security.DatabaseUserDetailsService(new cn.edu.club.account.AccountRepository(jdbc));
        assertTrue(identities.loadUserByUsername("legacy").isEnabled());
        assertFalse(identities.loadUserByUsername("legacy_disabled").isEnabled());
        assertTrue(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().matches(legacyPassword,identities.loadUserByUsername("legacy").getPassword()));
        assertEquals(List.of("ADMIN","CLUB_MANAGER","STUDENT"), jdbc.queryForList("SELECT role_code FROM app_role ORDER BY role_code", String.class));
    }

    @Test void savesNormalizedFieldsAndRetainsDisabledName() {
        var club = service.create("  Chess  ", null);
        assertEquals("Chess", club.name()); assertEquals("", club.description());
        service.update(club.clubId(), "Chess club", "新简介");
        assertEquals("新简介", service.list().get(0).description());
        service.disable(club.clubId());
        code("CLUB_NAME_CONFLICT", () -> service.create("CHESS CLUB", ""));
        assertEquals("DISABLED", service.list().get(0).status());
    }


    @Test void disabledClubCannotReleaseItsReservedNameByRenaming() {
        long id=club("Reserved"); service.disable(id);
        code("CLUB_NAME_RESERVED", () -> service.update(id,"Another", ""));
        code("CLUB_NAME_CONFLICT", () -> service.create("RESERVED", ""));
        assertEquals("Reserved", service.list().get(0).name());
        service.update(id,"Reserved","保留名称并更新说明");
        assertEquals("DISABLED",service.list().get(0).status());
    }

    @Test void developmentInitializerKeepsOfficialRoleAndPreservesIdsAndHashes() {
        var initializer=new cn.edu.club.account.DevelopmentAccounts(jdbc, transaction);
        String a=java.util.UUID.randomUUID().toString(), b=java.util.UUID.randomUUID().toString(), c=java.util.UUID.randomUUID().toString();
        initializer.initialize(a,b,c);
        var before=jdbc.queryForList("SELECT user_id,password_hash FROM app_user WHERE username LIKE 'dev_%' ORDER BY user_id");
        initializer.initialize(a,b,c);
        assertEquals(before,jdbc.queryForList("SELECT user_id,password_hash FROM app_user WHERE username LIKE 'dev_%' ORDER BY user_id"));
        assertEquals("CLUB_MANAGER",jdbc.queryForObject("SELECT role_code FROM app_user WHERE username='dev_manager'",String.class));
    }

    @Test void validatesBeforeWritingIncludingUnicodeLimits() {
        code("INVALID_CLUB_INPUT", () -> service.create(" ", ""));
        code("INVALID_CLUB_INPUT", () -> service.create("\u3000\u00a0", ""));
        var unicode=service.create("\u3000Chess\u3000", "");
        assertEquals("Chess",unicode.name());
        code("CLUB_NAME_CONFLICT", () -> service.create("Chess", ""));
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO club(name) VALUES (?)","\u3000Direct\u3000"));
        jdbc.update("DELETE FROM club WHERE club_id=?",unicode.clubId());
        code("INVALID_CLUB_INPUT", () -> service.create("a".repeat(101), ""));
        code("INVALID_CLUB_INPUT", () -> service.create("valid", "a".repeat(1001)));
        assertTrue(service.list().isEmpty());
        assertEquals(100, service.create("😀".repeat(100), "😀".repeat(1000)).name().codePointCount(0,200));
    }

    @Test void assignmentMovesAndUnassignsOnNextReadWithoutSession() {
        long a=club("A"), b=club("B"), user=user("organizer", "CLUB_MANAGER");
        service.assign(user,a);
        assertEquals(a,service.findMembership(user).orElseThrow().clubId());
        service.assign(user,b);
        assertEquals(b,service.findMembership(user).orElseThrow().clubId());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_organizer WHERE user_id=?",Integer.class,user));
        service.assign(user,null);
        assertTrue(service.findMembership(user).isEmpty());
    }

    @Test void samePrincipalUsesLatestDatabaseMembershipWithUnifiedAuthorization() {
        long a=club("A"), b=club("B");
        var principal=new cn.edu.club.security.AuthenticatedUser(legacyId,"legacy",legacyHash,
                cn.edu.club.security.UserRole.CLUB_MANAGER,cn.edu.club.security.AccountStatus.ACTIVE);
        var authentication=new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities());
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            var access=new cn.edu.club.security.AccessAuthorizer(new cn.edu.club.security.CurrentUserProvider());
            cn.edu.club.security.ClubMembershipResolver resolver=id -> service.findMembership(id).map(ClubRepository.Membership::clubId).orElse(null);
            service.assign(legacyId,a); access.requireSameClub(a,resolver);
            service.assign(legacyId,b);
            assertThrows(cn.edu.club.security.ResourceNotFoundException.class,()->access.requireSameClub(a,resolver));
            access.requireSameClub(b,resolver);
            service.disable(b); access.requireSameClub(b,resolver);
            transaction.executeWithoutResult(tx->assertEquals("DISABLED",service.lockMembership(legacyId,false).status()));
            code("CLUB_DISABLED",()->transaction.executeWithoutResult(tx->service.lockMembership(legacyId,true)));
            service.assign(legacyId,null);
            assertThrows(cn.edu.club.security.ResourceNotFoundException.class,()->access.requireSameClub(b,resolver));
            assertSame(authentication,org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication());
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    @Test void invalidAssignmentLeavesOriginalRelationship() {
        long a=club("A"); service.assign(legacyId,a);
        code("RESOURCE_NOT_FOUND", () -> service.assign(legacyId,Long.MAX_VALUE));
        code("RESOURCE_NOT_FOUND", () -> service.assign(Long.MAX_VALUE,a));
        long student=user("student","STUDENT");
        code("INVALID_ORGANIZER_ROLE", () -> service.assign(student,a));
        assertEquals(a,service.findMembership(legacyId).orElseThrow().clubId());
        assertTrue(service.findMembership(student).isEmpty());
    }

    @Test void databaseFailureRollsBackEarlierClubAndAssignmentChanges() {
        long a=club("A"), b=club("B"); service.assign(legacyId,a);
        long other=user("unassigned","CLUB_MANAGER");
        var failure=assertThrows(DataAccessException.class, () -> transaction.executeWithoutResult(status -> {
            service.update(a,"Changed", ""); service.assign(legacyId,b);
            jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (?,?)", other,Long.MAX_VALUE);
        }));
        assertEquals(1452,((java.sql.SQLException)failure.getRootCause()).getErrorCode());
        assertEquals("A",service.list().get(0).name());
        assertEquals(a,service.findMembership(legacyId).orElseThrow().clubId());
    }

    @Test void softDisablePreservesMembershipAndEventsAndSeparatesReadWrite() {
        long a=club("A"); service.assign(legacyId,a);
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES (?,'PUBLISHED','2030-01-01',10)",a);
        var deleteFailure=assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM club WHERE club_id=?",a));
        assertEquals(1451,((java.sql.SQLException)deleteFailure.getRootCause()).getErrorCode());
        service.disable(a); service.disable(a);
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_event WHERE club_id=?",Integer.class,a));
        assertEquals(a,service.findMembership(legacyId).orElseThrow().clubId());
        transaction.executeWithoutResult(status -> assertEquals("DISABLED",service.lockMembership(legacyId,false).status()));
        code("CLUB_DISABLED", () -> transaction.executeWithoutResult(status -> service.lockMembership(legacyId,true)));
        code("CLUB_DISABLED", () -> transaction.executeWithoutResult(status -> service.requireActiveClub(a)));
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class, () -> service.requireActiveClub(a));
    }


    @Test void sharedStatusLockAllowsIndependentBusinessButBlocksDisableUntilCommit() throws Exception {
        long a=club("A"); var pool=Executors.newSingleThreadExecutor();
        try {
            transaction.executeWithoutResult(status -> {
                service.requireActiveClub(a);
                try {
                    assertTrue(pool.submit(() -> transaction.execute(tx -> { service.requireActiveClub(a); return true; })).get(5,TimeUnit.SECONDS));
                    assertNowaitBlocked(pool,"SELECT club_id FROM club WHERE club_id=? FOR UPDATE NOWAIT",a);
                } catch (Exception e) { throw new AssertionError(e); }
            });
            service.disable(a);
            code("CLUB_DISABLED",()->transaction.executeWithoutResult(tx->service.requireActiveClub(a)));
        } finally { pool.shutdownNow(); }
    }

    @Test void membershipLockBlocksReassignmentAndNextTransactionSeesNewOrMissingClub() {
        long a=club("A"),b=club("B"); service.assign(legacyId,a);
        var pool=Executors.newSingleThreadExecutor();
        try {
            transaction.executeWithoutResult(status -> {
                assertEquals(a,service.lockMembership(legacyId,true).clubId());
                assertNowaitBlocked(pool,"SELECT user_id FROM app_user WHERE user_id=? FOR UPDATE NOWAIT",legacyId);
            });
            service.assign(legacyId,b);
            transaction.executeWithoutResult(tx->assertEquals(b,service.lockMembership(legacyId,true).clubId()));
            service.assign(legacyId,null);
            code("RESOURCE_NOT_FOUND",()->transaction.executeWithoutResult(tx->service.lockMembership(legacyId,true)));
        } finally { pool.shutdownNow(); }
    }

    @Test void roleRecheckUsesAuthorizationErrorWhileAssignmentValidatesTarget() {
        long a=club("A"),actor=user("demoted","CLUB_MANAGER"); service.assign(actor,a);
        jdbc.update("UPDATE app_user SET role_code='STUDENT' WHERE user_id=?",actor);
        var failure=assertThrows(ClubFailure.class,()->transaction.executeWithoutResult(tx->service.lockMembership(actor,true)));
        assertEquals(403,failure.status()); assertEquals("ACCESS_DENIED",failure.code());
        code("INVALID_ORGANIZER_ROLE",()->service.assign(actor,a));
    }

    void assertNowaitBlocked(ExecutorService pool,String sql,long id) {
        try {
            var outcome=pool.submit(() -> transaction.execute(tx -> jdbc.queryForObject(sql,Long.class,id)));
            var failure=assertThrows(ExecutionException.class,()->outcome.get(5,TimeUnit.SECONDS));
            assertTrue(failure.getCause() instanceof DataAccessException);
            assertEquals(3572,((java.sql.SQLException)((DataAccessException)failure.getCause()).getRootCause()).getErrorCode());
        } catch (Exception e) { throw new AssertionError(e); }
    }

    @Test void concurrentCaseInsensitiveNamesHaveOneWinner() throws Exception {
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1); var winners=new AtomicInteger();
        try {
            var one=pool.submit(() -> createConcurrent(start,"Chess",winners));
            var two=pool.submit(() -> createConcurrent(start,"CHESS",winners));
            start.countDown(); one.get(10,TimeUnit.SECONDS); two.get(10,TimeUnit.SECONDS);
            assertEquals(1,winners.get()); assertEquals(1,service.list().size());
        } finally { pool.shutdownNow(); }
    }
    void createConcurrent(CountDownLatch start, String name, AtomicInteger winners) {
        try { start.await(); service.create(name,""); winners.incrementAndGet(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
        catch (ClubFailure e) { assertEquals("CLUB_NAME_CONFLICT",e.code()); }
    }

    @Test void concurrentAssignmentsKeepExactlyOneRelationship() throws Exception {
        long a=club("A"),b=club("B"); var start=new CountDownLatch(1); var pool=Executors.newFixedThreadPool(2);
        try {
            var one=pool.submit(() -> assignConcurrent(start,a)); var two=pool.submit(() -> assignConcurrent(start,b));
            start.countDown(); one.get(10,TimeUnit.SECONDS); two.get(10,TimeUnit.SECONDS);
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_organizer WHERE user_id=?",Integer.class,legacyId));
            assertTrue(List.of(a,b).contains(service.findMembership(legacyId).orElseThrow().clubId()));
        } finally { pool.shutdownNow(); }
    }
    void assignConcurrent(CountDownLatch start, long club) {
        try { start.await(); service.assign(legacyId,club); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
    }
}
