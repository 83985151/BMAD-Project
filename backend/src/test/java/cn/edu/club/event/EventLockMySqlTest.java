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
    static JdbcTemplate observer;
    static String testSchema;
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
        DriverManagerDataSource dsForObserver=context.getBean(DriverManagerDataSource.class);
        String observerUser=System.getenv("EVENT_LOCK_OBSERVER_USER");
        String observerPassword=System.getenv("EVENT_LOCK_OBSERVER_PASSWORD");
        if(observerUser==null || observerPassword==null) {
            throw new IllegalArgumentException("需要隔离脚本创建的只读锁观测账号");
        }
        // 独立数据源，不加入持锁线程的事务，不在业务账号上增加观测权限。
        testSchema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        String observerUrl=dsForObserver.getUrl().replace("/"+testSchema+"?","/performance_schema?");
        observer=new JdbcTemplate(new DriverManagerDataSource(
            observerUrl+"&connectTimeout=2000&socketTimeout=2000",observerUser,observerPassword));
        observer.setQueryTimeout(2);
        assertEquals("performance_schema",observer.queryForObject("SELECT DATABASE()",String.class));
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
        // 本套件固定验证V2→V3；后续报名迁移由独立存储套件验证。
        Flyway.configure().dataSource(ds).target("3").load().migrate();
        assertEquals(accountBaseline, jdbc.queryForList("SELECT * FROM app_user ORDER BY user_id"));
        assertThrows(DataAccessException.class,() -> observer.queryForObject(
            "SELECT COUNT(*) FROM "+testSchema+".app_user",Integer.class));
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
        Flyway flyway=Flyway.configure().dataSource(ds).target("3").load();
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
        CompletableFuture<Long> waitingConnection=new CompletableFuture<>();
        TransactionStatus owner=manager.getTransaction(tx);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try {
            access.lockForRegistration(1L);
            long ownerConnection=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);
            Future<RegistrationDecision> waiter=executor.submit(() -> {
              try {
                return tx.execute(status -> {
                assertTrue(time.now().isBefore(deadline));
                waitingConnection.complete(jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class));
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
                });
              } catch(RuntimeException | Error failure) {
                waitingConnection.completeExceptionally(failure);
                throw failure;
              }
            });
            long waiterConnection=waitingConnection.get(10,TimeUnit.SECONDS);
            assertNotEquals(ownerConnection,waiterConnection);
            Map<String,Object> evidence=awaitDatabaseLockWait(ownerConnection,waiterConnection,waiter);
            assertFalse(waiter.isDone(),"确认数据库锁等待时，等待者不能已结束");
            evidence.put("confirmed_before_owner_commit",true);
            evidence.put("waiter_incomplete_when_observed",true);
            System.out.println("EVENT_LOCK_WAIT_EVIDENCE="+
                new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(evidence));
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


    private static Map<String,Object> awaitDatabaseLockWait(
            long ownerConnection,long waiterConnection,Future<?> waiter) throws Exception {
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        while(System.nanoTime()<limit) {
            List<Map<String,Object>> rows=observer.queryForList("""
                SELECT requesting_thread.PROCESSLIST_ID AS waiting_connection,
                       blocking_thread.PROCESSLIST_ID AS blocking_connection,
                       requested.OBJECT_SCHEMA AS object_schema,
                       requested.OBJECT_NAME AS object_name,
                       requested.INDEX_NAME AS index_name,
                       requested.LOCK_TYPE AS lock_type,
                       requested.LOCK_DATA AS record_key,
                       requested.LOCK_STATUS AS waiting_status,
                       held.LOCK_STATUS AS blocking_status
                FROM performance_schema.data_lock_waits waits
                JOIN performance_schema.threads requesting_thread
                  ON requesting_thread.THREAD_ID=waits.REQUESTING_THREAD_ID
                JOIN performance_schema.threads blocking_thread
                  ON blocking_thread.THREAD_ID=waits.BLOCKING_THREAD_ID
                JOIN performance_schema.data_locks requested
                  ON requested.ENGINE=waits.ENGINE
                 AND requested.ENGINE_LOCK_ID=waits.REQUESTING_ENGINE_LOCK_ID
                JOIN performance_schema.data_locks held
                  ON held.ENGINE=waits.ENGINE
                 AND held.ENGINE_LOCK_ID=waits.BLOCKING_ENGINE_LOCK_ID
                WHERE requesting_thread.PROCESSLIST_ID=?
                  AND blocking_thread.PROCESSLIST_ID=?
                  AND requested.OBJECT_SCHEMA=?
                  AND held.OBJECT_SCHEMA=?
                  AND requested.OBJECT_NAME='club_event' AND held.OBJECT_NAME='club_event'
                  AND requested.INDEX_NAME='PRIMARY' AND held.INDEX_NAME='PRIMARY'
                  AND requested.LOCK_TYPE='RECORD' AND held.LOCK_TYPE='RECORD'
                  AND requested.LOCK_DATA='1' AND held.LOCK_DATA='1'
                  AND requested.LOCK_STATUS='WAITING' AND held.LOCK_STATUS='GRANTED'
                """,waiterConnection,ownerConnection,testSchema,testSchema);
            if(!rows.isEmpty()) {
                assertEquals(1,rows.size(),"应精确匹配本次主键记录的等待依赖");
                return rows.get(0);
            }
            if(waiter.isDone()) {
                waiter.get();
                fail("等待者已经结束，但没有观测到本次活动记录的数据库锁等待");
            }
            // 这里只给数据库观测轮询让出时间，不以固定等待时长证明锁已发生。
            Thread.sleep(25);
        }
        throw new AssertionError("10秒内未观测到本次等待连接被持锁连接阻塞；不释放事务冒充成功等待");
    }

}
