package cn.edu.club.event;

import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import cn.edu.club.time.BusinessTime;
import cn.edu.club.registration.domain.*;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.flywaydb.core.Flyway;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.*;

/** 显式启用的真实 MySQL 测试；不连接开发库，不使用 H2 或模拟行锁。 */
@EnabledIfEnvironmentVariable(named = "EVENT_LOCK_MYSQL_TEST", matches = "true")
class EventLockMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc;
    static EventRegistrationAccess access;
    static PlatformTransactionManager manager;
    static TransactionTemplate tx;
    static List<Map<String,Object>> accountBaseline;

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean DriverManagerDataSource dataSource() {
            String url = System.getenv("EVENT_LOCK_TEST_URL");
            if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_event_lock_[0-9a-f]{12}\\?.*")) {
                throw new IllegalArgumentException("仅允许脚本创建的本机隔离测试库");
            }
            return new DriverManagerDataSource(url, System.getenv("EVENT_LOCK_TEST_USER"),
                    System.getenv("EVENT_LOCK_TEST_PASSWORD"));
        }
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds) { return new JdbcTemplate(ds); }
        @Bean PlatformTransactionManager transactionManager(DriverManagerDataSource ds) {
            return new DataSourceTransactionManager(ds);
        }
        @Bean EventRegistrationAccess eventAccess(JdbcTemplate jdbc) {
            return new JdbcEventRegistrationAccess(jdbc);
        }
    }

    @BeforeAll static void connect() {
        context = new AnnotationConfigApplicationContext(Config.class);
        jdbc = context.getBean(JdbcTemplate.class);
        access = context.getBean(EventRegistrationAccess.class);
        manager = context.getBean(PlatformTransactionManager.class);
        tx = template(TransactionDefinition.ISOLATION_READ_COMMITTED, false);
        assertTrue(jdbc.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        DriverManagerDataSource ds = context.getBean(DriverManagerDataSource.class);
        Flyway.configure().dataSource(ds).target("2").load().migrate();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='club_event'", Integer.class));
        // 在V2先写真实账号，确保V3升级保留ID/摘要/角色/状态/时间。
        String privateHash = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
            .encode(java.util.UUID.randomUUID().toString());
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code,account_status,created_at,updated_at) VALUES ('migration_probe',?,'STUDENT','DISABLED','2026-11-08 01:00:00.123','2026-11-08 01:01:00.456')", privateHash);
        accountBaseline=jdbc.queryForList("SELECT * FROM app_user ORDER BY user_id");
        Flyway.configure().dataSource(ds).load().migrate();
        assertEquals(accountBaseline, jdbc.queryForList("SELECT * FROM app_user ORDER BY user_id"));
        // 仅测试夹具，模拟同连接关联写；不是C的报名表或真实报名集成。
        jdbc.execute("CREATE TABLE event_lock_probe (event_id BIGINT PRIMARY KEY, marker INT NOT NULL) ENGINE=InnoDB");
    }

    @AfterAll static void close() { if (context != null) context.close(); }

    static TransactionTemplate template(int isolation, boolean readOnly) {
        TransactionTemplate template = new TransactionTemplate(manager);
        template.setIsolationLevel(isolation);
        template.setReadOnly(readOnly);
        return template;
    }

    @BeforeEach void seed() {
        jdbc.update("DELETE FROM event_lock_probe");
        jdbc.update("DELETE FROM club_event");
        jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,registration_closed,deadline,capacity) VALUES (1, 7, 'PUBLISHED', false, '2026-11-08 01:30:00.123', 30)");
    }

    @Test void rejectsCallsWithoutAnOuterTransaction() {
        assertThrows(IllegalTransactionStateException.class, () -> access.lockForRegistration(1L));
    }

    @Test void rejectsWrongIsolationAndReadOnlyTransactions() {
        assertThrows(IllegalTransactionStateException.class, () ->
            template(TransactionDefinition.ISOLATION_REPEATABLE_READ, false)
                .execute(status -> access.lockForRegistration(1L)));
        assertThrows(IllegalTransactionStateException.class, () ->
            template(TransactionDefinition.ISOLATION_READ_COMMITTED, true)
                .execute(status -> access.lockForRegistration(1L)));
    }

    @Test void rejectsAnOuterTransactionBoundToAnotherDataSource() {
        DriverManagerDataSource original = context.getBean(DriverManagerDataSource.class);
        DriverManagerDataSource other = new DriverManagerDataSource(
            original.getUrl(), original.getUsername(), original.getPassword());
        TransactionTemplate otherTransaction = new TransactionTemplate(new DataSourceTransactionManager(other));
        otherTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThrows(IllegalTransactionStateException.class,
            () -> otherTransaction.execute(status -> access.lockForRegistration(1L)));
        assertThrows(IllegalTransactionStateException.class, () -> otherTransaction.execute(status -> {
            // 预读会注册同步连接，但并不代表该数据源已开始物理事务。
            assertEquals(1, jdbc.queryForObject("SELECT 1", Integer.class));
            return access.lockForRegistration(1L);
        }));
    }

    @Test void rejectsInvalidAndMissingIds() {
        for (Long id : new Long[] {null, 0L, -1L}) {
            assertThrows(IllegalArgumentException.class, () -> tx.execute(status -> access.lockForRegistration(id)));
        }
        assertThrows(EventNotFoundException.class, () -> tx.execute(status -> access.lockForRegistration(999L)));
    }

    @Test void returnsLatestClosedCancelledAndPastDeadlineInformation() {
        for (String state : List.of("PUBLISHED", "CANCELLED", "FUTURE_TEST_STATE")) {
            jdbc.update("UPDATE club_event SET lifecycle=?, registration_closed=true, public_cancellation_reason='公开原因' WHERE event_id=1", state);
            LockedEvent event = tx.execute(status -> access.lockForRegistration(1L));
            assertEquals(7L, event.clubId());
            assertEquals(state, event.lifecycle().code());
            assertTrue(event.registrationClosed());
            assertEquals("公开原因", event.publicCancellationReason());
            assertEquals(30, event.capacity());
        }
    }

    @Test void utcDatetimeMappingDoesNotDependOnJvmDefaultZone() {
        TimeZone previous = TimeZone.getDefault();
        try {
            for (String zone : List.of("Asia/Shanghai", "America/New_York")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                for(String sessionZone : List.of("+00:00", "+08:00", "-05:00")) {
                    assertEquals(Instant.parse("2026-11-08T01:30:00.123Z"), tx.execute(status -> {
                        jdbc.execute("SET SESSION time_zone='" + sessionZone + "'");
                        return access.lockForRegistration(1L).deadline();
                    }));
                }
            }
        } finally { TimeZone.setDefault(previous); }
    }

    @Test void rowLockSurvivesServiceReturnUntilOuterCommitAndProtectsLatestState() throws Exception {
        TransactionStatus owner = manager.getTransaction(tx);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            access.lockForRegistration(1L);
            long ownerConnection = jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class);
            Future<Boolean> blocked = executor.submit(() -> tx.execute(status -> {
                assertNotEquals(ownerConnection, jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class));
                assertEquals("READ-COMMITTED", jdbc.queryForObject("SELECT @@transaction_isolation", String.class));
                jdbc.execute("SET SESSION innodb_lock_wait_timeout=1");
                assertThrows(CannotAcquireLockException.class, () -> access.lockForRegistration(1L));
                status.setRollbackOnly();
                return true;
            }));
            assertTrue(blocked.get(10, TimeUnit.SECONDS));
            // 等待超时必须先于其他写操作，避免 UPDATE 的锁掩盖服务缺失行锁。
            jdbc.update("UPDATE club_event SET capacity=42 WHERE event_id=1");
            manager.commit(owner);
            assertEquals(42, executor.submit(() -> tx.execute(status -> access.lockForRegistration(1L)))
                .get(10, TimeUnit.SECONDS).capacity());
        } finally {
            if (!owner.isCompleted()) manager.rollback(owner);
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test void outerFailureRollsBackChangesAndReleasesLock() throws Exception {
        assertThrows(IllegalStateException.class, () -> tx.execute(status -> {
            access.lockForRegistration(1L);
            jdbc.update("UPDATE club_event SET capacity=99, registration_closed=true WHERE event_id=1");
            jdbc.update("INSERT INTO event_lock_probe VALUES (1, 99)");
            throw new IllegalStateException("注入外层关联失败");
        }));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            LockedEvent event = executor.submit(() -> tx.execute(status -> access.lockForRegistration(1L)))
                .get(10, TimeUnit.SECONDS);
            assertEquals(30, event.capacity());
            assertFalse(event.registrationClosed());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM event_lock_probe", Integer.class));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test void v2UpgradeToV3CanValidateAndRepeatWithoutChangingRows() {
        DriverManagerDataSource ds=context.getBean(DriverManagerDataSource.class);
        Flyway flyway=Flyway.configure().dataSource(ds).load();
        assertEquals("3", flyway.info().current().getVersion().getVersion());
        flyway.validate();
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(accountBaseline, jdbc.queryForList("SELECT * FROM app_user ORDER BY user_id"));
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM app_role", Integer.class));
        assertEquals(30, tx.execute(status -> access.lockForRegistration(1L)).capacity());
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=true AND version IN ('1','2','3')", Integer.class));
    }

    @Test void rejectsInvalidStorageValuesAndGeneratesStableEventId() {
        for (String assignment : List.of("capacity=0", "capacity=-1", "registration_closed=2", "club_id=0", "lifecycle=''", "lifecycle=' PUBLISHED'")) {
            assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE club_event SET " + assignment + " WHERE event_id=1"));
        }
        assertEquals(30, tx.execute(status -> access.lockForRegistration(1L)).capacity());
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES (7,'PUBLISHED','2026-11-08 01:30:00.123',1)");
        List<Long> ids=jdbc.queryForList("SELECT event_id FROM club_event ORDER BY event_id", Long.class);
        assertEquals(2, ids.size());
        assertTrue(ids.get(1)>1);
    }

    @Test void lockingOneEventDoesNotBlockAnotherEvent() throws Exception {
        jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity) VALUES (2,7,'PUBLISHED','2026-11-08 01:30:00.123',1)");
        TransactionStatus owner=manager.getTransaction(tx);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try {
            access.lockForRegistration(1L);
            assertEquals(2L, executor.submit(() -> tx.execute(status -> {
                jdbc.execute("SET SESSION innodb_lock_wait_timeout=1");
                return access.lockForRegistration(2L).eventId();
            })).get(10, TimeUnit.SECONDS));
        } finally {
            if(!owner.isCompleted()) manager.rollback(owner);
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }


    @Test void successfulWaiterReadsCommittedSnapshotThenChecksTheNewAuthoritativeTime() throws Exception {
        Instant deadline=Instant.parse("2026-11-08T01:30:00.123Z");
        AtomicReference<Instant> instant=new AtomicReference<>(deadline.minusMillis(1));
        BusinessTime time=new BusinessTime(new Clock() {
            public ZoneId getZone(){return ZoneOffset.UTC;}
            public Clock withZone(ZoneId zone){return this;}
            public Instant instant(){return instant.get();}
        });
        CountDownLatch started=new CountDownLatch(1);
        TransactionStatus owner=manager.getTransaction(tx);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try {
            access.lockForRegistration(1L);
            Future<RegistrationDecision> waiter=executor.submit(() -> tx.execute(status -> {
                assertTrue(time.now().isBefore(deadline));
                started.countDown();
                LockedEvent locked=access.lockForRegistration(1L);
                assertEquals(42, locked.capacity());
                assertEquals("PUBLISHED", locked.lifecycle().code());
                Instant afterLock=time.now();
                assertEquals(deadline, afterLock);
                // 仅已知PUBLISHED夹具与C纯决策的组合，不冒充真实登录/报名持久化。
                return new RegistrationDecisionPolicy().decide(new RegistrationFacts(
                    new RegistrationFacts.Activity(false,false,locked.deadline(),locked.capacity(),0),
                    afterLock,new RegistrationFacts.Request("waiter",RegistrationFacts.Preconditions.absent()),
                    Optional.empty(),Optional.empty(),Optional.empty()));
            }));
            assertTrue(started.await(10,TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> waiter.get(200,TimeUnit.MILLISECONDS));
            jdbc.update("UPDATE club_event SET capacity=42 WHERE event_id=1");
            instant.set(deadline.plusNanos(999999));
            manager.commit(owner);
            RegistrationDecision result=waiter.get(10,TimeUnit.SECONDS);
            assertEquals(RegistrationDecision.Kind.REJECTED,result.kind());
            assertEquals(java.util.Set.of(RegistrationDecision.Reason.DEADLINE_REACHED),result.reasons());
        } finally {
            if(!owner.isCompleted()) manager.rollback(owner);
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10,TimeUnit.SECONDS));
        }
    }

}
