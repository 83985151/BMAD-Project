package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="EVENT_CREATION_MYSQL_TEST",matches="true")
class EventCreationMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc, observer; static String schema; static ClubService clubs; static EventCreationService events;
    static PendingEventEditService editor; static TransactionTemplate tx; static long userId, clubId; static ProbeClock clock;
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString());
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123999999Z");
    static class ProbeClock extends Clock {
        volatile Runnable probe=()->{}; volatile Instant value=NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){probe.run();return value;}
    }
    @Configuration @EnableTransactionManagement static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean ClubRepository clubRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean EventCreationRepository eventRepository(JdbcTemplate jdbc){return new EventCreationRepository(jdbc);}
        @Bean CurrentUserProvider current(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider current){return new AccessAuthorizer(current);}
        @Bean ProbeClock clock(){return new ProbeClock();}
        @Bean BusinessTime time(ProbeClock clock){return new BusinessTime(clock);}
        @Bean PendingEventEditService editor(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new PendingEventEditService(repo,clubs,access,time);}
        @Bean EventCreationService events(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new EventCreationService(repo,clubs,access,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许本机隔离测试库");
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        var ds=context.getBean(DriverManagerDataSource.class);
        schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        String observerUser=System.getenv("CLUB_MANAGEMENT_OBSERVER_USER");
        String observerPassword=System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD");
        if(observerUser==null || observerPassword==null)throw new IllegalArgumentException("需要独立只读锁观测账号");
        observer=new JdbcTemplate(new DriverManagerDataSource(
            ds.getUrl().replace("/"+schema+"?","/performance_schema?")+"&connectTimeout=2000&socketTimeout=2000",
            observerUser,observerPassword));
        observer.setQueryTimeout(2);
        assertEquals("performance_schema",observer.queryForObject("SELECT DATABASE()",String.class));
        // This suite has its own fresh database; migrate 1-5 then add an intentionally minimal legacy row.
        Flyway.configure().dataSource(ds).target("5").load().migrate();
        jdbc.update("INSERT INTO club(name) VALUES ('legacy-migration')");
        long legacyClub=jdbc.queryForObject("SELECT club_id FROM club WHERE name='legacy-migration'",Long.class);
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES (?,'PENDING_REVIEW','2030-01-02',1)",legacyClub);
        Flyway.configure().dataSource(ds).load().migrate();
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_event WHERE title IS NULL AND content IS NULL AND location IS NULL AND starts_at IS NULL AND created_at IS NULL AND lifecycle='PENDING_REVIEW'",Integer.class));
        jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");
        clubs=context.getBean(ClubService.class);events=context.getBean(EventCreationService.class);clock=context.getBean(ProbeClock.class);
        editor=context.getBean(PendingEventEditService.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        clock.probe=()->{};clock.value=NOW;jdbc.update("DELETE FROM club_organizer");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");jdbc.update("DELETE FROM app_user");
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('manager',?,'CLUB_MANAGER')",HASH);
        userId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='manager'",Long.class);
        clubId=clubs.create("Club","").clubId();clubs.assign(userId,clubId);
    }
    static <T>T asManager(Supplier<T> action){
        var principal=new AuthenticatedUser(userId,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
    }
    ObjectNode valid(){try{return (ObjectNode)new ObjectMapper().readTree(EventCreationMvcTest.BODY);}catch(Exception e){throw new AssertionError(e);}}
    @Test void persistenceRefreshAndLegacyMigration(){
        var input=valid().put("registrationStartsAt","2030-01-01T09:00:00.456987654+08:00")
            .put("deadline","2030-01-02T08:12:13.456987654+08:00").put("startsAt","2030-01-03T01:23:45.789123456-05:00");
        var created=asManager(()->events.create(input));var read=asManager(()->events.read(created.eventId()));
        assertEquals(Instant.parse("2030-01-02T00:12:13.456Z"),created.deadline());
        assertEquals(Instant.parse("2030-01-01T01:00:00.456Z"),created.registrationStartsAt());
        assertEquals(LocalDateTime.parse("2030-01-01T01:00:00.456"),jdbc.queryForObject("SELECT registration_starts_at FROM club_event WHERE event_id=?",LocalDateTime.class,created.eventId()));
        assertEquals(created.registrationStartsAt(),tx.execute(status -> new JdbcEventRegistrationAccess(jdbc)
            .lockForRegistration(created.eventId()).registrationStartsAt()));
        assertEquals(Instant.parse("2030-01-03T06:23:45.789Z"),created.startsAt());
        assertEquals(LocalDateTime.parse("2030-01-02T00:12:13.456"),jdbc.queryForObject("SELECT deadline FROM club_event WHERE event_id=?",LocalDateTime.class,created.eventId()));
        assertEquals(LocalDateTime.parse("2030-01-03T06:23:45.789"),jdbc.queryForObject("SELECT starts_at FROM club_event WHERE event_id=?",LocalDateTime.class,created.eventId()));
        assertEquals(created,read);assertEquals("X",read.title());assertEquals("L",read.location());
        assertEquals("PENDING_REVIEW",read.lifecycle());assertFalse(read.registrationClosed());assertNull(read.publicCancellationReason());
        assertEquals(Instant.parse("2030-01-01T00:00:00.123Z"),read.createdAt());assertEquals(1,asManager(()->events.list()).size());
    }
    @Test void unicodeMaximaRoundtripThroughMysql() {
        var input=valid().put("title","😀".repeat(100)).put("location","😀".repeat(200)).put("content","😀".repeat(5000));
        var created=asManager(()->events.create(input));var read=asManager(()->events.read(created.eventId()));
        assertEquals(input.get("title").textValue(),read.title());assertEquals(input.get("location").textValue(),read.location());assertEquals(input.get("content").textValue(),read.content());
        assertEquals(input.get("title").textValue(),jdbc.queryForObject("SELECT title FROM club_event WHERE event_id=?",String.class,created.eventId()));
        assertEquals(input.get("location").textValue(),jdbc.queryForObject("SELECT location FROM club_event WHERE event_id=?",String.class,created.eventId()));
        assertEquals(input.get("content").textValue(),jdbc.queryForObject("SELECT content FROM club_event WHERE event_id=?",String.class,created.eventId()));
    }
    @Test void invalidTimeAndInputNeverPersistIncludingMillisBoundaries(){
        for(String deadline:new String[]{"2030-01-01T00:00:00.123999999Z","2030-01-01T00:00:00.122Z","2030-01-03T00:00:00Z","2030-01-04T00:00:00Z"}){
            var body=valid().put("deadline",deadline);assertThrows(EventInputFailure.class,()->asManager(()->events.create(body)));
        }
        var equalAfterTruncation=valid().put("deadline","2030-01-02T00:00:00.123000001Z").put("startsAt","2030-01-02T00:00:00.123999999Z");
        assertThrows(EventInputFailure.class,()->asManager(()->events.create(equalAfterTruncation)));
        assertThrows(EventInputFailure.class,()->asManager(()->events.create(valid().put("clubId",clubId))));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
        assertNotNull(asManager(()->events.create(valid().put("deadline","2030-01-01T00:00:00.124Z"))));
    }
    @Test void outerFailureRollsBackCreatedEvent(){
        assertThrows(IllegalStateException.class,()->asManager(()->tx.execute(status->{events.create(valid());throw new IllegalStateException("rollback");})));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
    }
    @Test void currentMembershipControlsHistoricalAccessAndDisabledReads(){
        var old=asManager(()->events.create(valid()));long other=clubs.create("Other","").clubId();clubs.assign(userId,other);
        assertThrows(ResourceNotFoundException.class,()->asManager(()->events.read(old.eventId())));assertTrue(asManager(()->events.list()).isEmpty());
        var fresh=asManager(()->events.create(valid()));assertEquals(other,fresh.clubId());assertEquals(clubId,jdbc.queryForObject("SELECT club_id FROM club_event WHERE event_id=?",Long.class,old.eventId()));
        clubs.disable(other);assertEquals(fresh,asManager(()->events.read(fresh.eventId())));
        assertEquals("CLUB_DISABLED",assertThrows(ClubFailure.class,()->asManager(()->events.create(valid()))).code());
        clubs.assign(userId,null);assertEquals("RESOURCE_NOT_FOUND",assertThrows(ClubFailure.class,()->asManager(()->events.create(valid()))).code());
    }
    @Test void clockIsReadOnlyAfterUserMembershipAndClubAreLocked() throws Exception {
        var pool=Executors.newSingleThreadExecutor();
        try{
            clock.probe=()->{
                for(String sql:new String[]{"SELECT user_id FROM app_user WHERE user_id="+userId+" FOR UPDATE NOWAIT","SELECT user_id FROM club_organizer WHERE user_id="+userId+" FOR UPDATE NOWAIT","SELECT club_id FROM club WHERE club_id="+clubId+" FOR UPDATE NOWAIT"}){
                    try{var f=pool.submit(()->tx.execute(t->jdbc.queryForObject(sql,Long.class)));var ex=assertThrows(ExecutionException.class,()->f.get(5,TimeUnit.SECONDS));assertInstanceOf(org.springframework.dao.DataAccessException.class,ex.getCause());assertEquals(3572,((java.sql.SQLException)((org.springframework.dao.DataAccessException)ex.getCause()).getRootCause()).getErrorCode());}catch(Exception e){throw new AssertionError(e);}
                }
            };
            asManager(()->events.create(valid()));
        }finally{clock.probe=()->{};pool.shutdownNow();}
    }
    @Test void disableBeforeSubmissionCommitsMakesWaitingCreateReject() throws Exception {
        var pool=Executors.newSingleThreadExecutor();var waitingConnection=new CompletableFuture<Long>();
        try {
            Future<?>[] work=new Future<?>[1];
            tx.executeWithoutResult(t->{
                clubs.disable(clubId);
                long owner=connectionId();
                work[0]=submitWaiting(pool,waitingConnection,()->asManager(()->events.create(valid())));
                confirmLockWait("disable-before-create",owner,waitingConnection,work[0],"club",clubId);
            });
            var ex=assertThrows(ExecutionException.class,()->work[0].get(10,TimeUnit.SECONDS));
            assertEquals("CLUB_DISABLED",assertInstanceOf(ClubFailure.class,ex.getCause()).code());
            assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
        } finally { stop(pool); }
    }
    @Test void reassignmentBeforeSubmissionCommitsUsesNewClub() throws Exception {
        long other=clubs.create("Other","").clubId();var pool=Executors.newSingleThreadExecutor();
        var waitingConnection=new CompletableFuture<Long>();
        try {
            var pending=new java.util.concurrent.atomic.AtomicReference<Future<EventCreationRepository.Event>>();
            tx.executeWithoutResult(t->{
                clubs.assign(userId,other);
                long owner=connectionId();
                pending.set(submitWaiting(pool,waitingConnection,()->asManager(()->events.create(valid()))));
                confirmLockWait("reassign-before-create",owner,waitingConnection,pending.get(),"app_user",userId);
            });
            assertEquals(other,pending.get().get(10,TimeUnit.SECONDS).clubId());
        } finally { stop(pool); }
    }
    @Test void creationBeforeDisableCommitsKeepsPendingHistory() throws Exception {
        var pool=Executors.newSingleThreadExecutor();var waitingConnection=new CompletableFuture<Long>();
        try {
            Future<?>[] pending=new Future<?>[1];
            var created=asManager(()->tx.execute(t->{
                var event=events.create(valid());long owner=connectionId();
                pending[0]=submitWaiting(pool,waitingConnection,()->clubs.disable(clubId));
                confirmLockWait("create-before-disable",owner,waitingConnection,pending[0],"club",clubId);
                return event;
            }));
            pending[0].get(10,TimeUnit.SECONDS);assertEquals(created,asManager(()->events.read(created.eventId())));
            assertEquals("CLUB_DISABLED",assertThrows(ClubFailure.class,()->asManager(()->events.create(valid()))).code());
        } finally { stop(pool); }
    }

    @Test void pendingEditPersistenceStaleSnapshotAndRollback() {
        var before=asManager(()->events.create(valid()));String token=PendingEventEditService.editToken(before);
        var after=asManager(()->editor.edit(before.eventId(),valid().put("title","edited").put("deadline","2030-01-02T00:00:00.456999Z"),token));
        assertEquals(before.eventId(),after.eventId());assertEquals(before.clubId(),after.clubId());assertEquals(before.createdAt(),after.createdAt());
        assertEquals("PENDING_REVIEW",after.lifecycle());assertEquals("edited",after.title());assertEquals(Instant.parse("2030-01-02T00:00:00.456Z"),after.deadline());
        assertThrows(PendingEventConflict.class,()->asManager(()->editor.edit(before.eventId(),valid(),token)));
        assertEquals(after,asManager(()->events.read(before.eventId())));
        assertThrows(IllegalStateException.class,()->asManager(()->tx.execute(status->{editor.edit(after.eventId(),valid().put("title","rollback"),PendingEventEditService.editToken(after));throw new IllegalStateException("forced rollback after update");})));
        assertEquals(after,asManager(()->events.read(before.eventId())));
    }
    @Test void invalidAndExpiredPendingEditNeverChangesData() {
        var before=asManager(()->events.create(valid()));String token=PendingEventEditService.editToken(before);
        for(String field:List.of("title","content","location","capacity","deadline","startsAt","lifecycle")) {
            var body=valid();if(field.equals("capacity"))body.put(field,0);else body.put(field,"");
            assertThrows(EventInputFailure.class,()->asManager(()->editor.edit(before.eventId(),body,token)));
            assertEquals(before,asManager(()->events.read(before.eventId())));
        }
        jdbc.update("UPDATE club_event SET deadline='2020-01-01' WHERE event_id=?",before.eventId());
        var expired=asManager(()->events.read(before.eventId()));
        var future=asManager(()->editor.edit(expired.eventId(),valid(),PendingEventEditService.editToken(expired)));
        assertEquals(before.deadline(),future.deadline());
    }
    @Test void editAfterDisableOrReassignmentUsesLatestMembershipAndHidesForeignStatus() {
        var before=asManager(()->events.create(valid()));String token=PendingEventEditService.editToken(before);clubs.disable(clubId);
        assertEquals(before,asManager(()->events.read(before.eventId())));
        assertEquals("CLUB_DISABLED",assertThrows(ClubFailure.class,()->asManager(()->editor.edit(before.eventId(),valid(),token))).code());
        var other=clubs.create("Other","");clubs.assign(userId,other.clubId());
        assertThrows(ResourceNotFoundException.class,()->asManager(()->editor.edit(before.eventId(),valid(),token)));
        clubs.assign(userId,null);
        assertEquals("RESOURCE_NOT_FOUND",assertThrows(ClubFailure.class,()->asManager(()->editor.edit(before.eventId(),valid(),token))).code());
        assertEquals("X",jdbc.queryForObject("SELECT title FROM club_event WHERE event_id=?",String.class,before.eventId()));
    }
    @Test void reviewSqlFixtureBeforeEditRejectsWaitingEdit() throws Exception {
        var before=asManager(()->events.create(valid()));String token=PendingEventEditService.editToken(before);
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            tx.executeWithoutResult(status->{
                // Explicit Story 2.3 SQL fixture, NOT an implemented review endpoint.
                jdbc.update("UPDATE club_event SET lifecycle='PUBLISHED' WHERE event_id=?",before.eventId());
                long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->asManager(()->editor.edit(before.eventId(),valid().put("title","must reject"),token)));
                confirmLockWait("review-sql-before-edit",owner,connection,pending[0],"club_event",before.eventId());
            });
            var failure=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS));assertInstanceOf(PendingEventConflict.class,failure.getCause());
            assertEquals("X",jdbc.queryForObject("SELECT title FROM club_event WHERE event_id=?",String.class,before.eventId()));
            assertEquals("PUBLISHED",jdbc.queryForObject("SELECT lifecycle FROM club_event WHERE event_id=?",String.class,before.eventId()));
        } finally {stop(pool);}
    }
    @Test void editBeforeReviewSqlFixtureMakesReviewReadLatestContent() throws Exception {
        var before=asManager(()->events.create(valid()));var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            asManager(()->tx.execute(status->{
                editor.edit(before.eventId(),valid().put("title","review sees edit"),PendingEventEditService.editToken(before));long owner=connectionId();
                pending[0]=submitWaiting(pool,connection,()->{
                    // Story 2.3 fixture locks and reads latest complete content before changing state.
                    var latest=context.getBean(EventCreationRepository.class).lock(before.eventId()).orElseThrow();assertEquals("review sees edit",latest.title());
                    jdbc.update("UPDATE club_event SET lifecycle='PUBLISHED' WHERE event_id=?",before.eventId());return latest;
                });
                confirmLockWait("edit-before-review-sql",owner,connection,pending[0],"club_event",before.eventId());return null;
            }));pending[0].get(10,TimeUnit.SECONDS);
            assertEquals("review sees edit",jdbc.queryForObject("SELECT title FROM club_event WHERE event_id=?",String.class,before.eventId()));
            assertEquals("PUBLISHED",jdbc.queryForObject("SELECT lifecycle FROM club_event WHERE event_id=?",String.class,before.eventId()));
        } finally {stop(pool);}
    }
    @Test void disableAndReassignBeforeEditBlockThenReject() throws Exception {
        for(String scenario:List.of("disable-before-edit","reassign-before-edit")) {
            // Each scenario gets an active club because disable is intentionally irreversible.
            long activeClub=clubs.create(scenario,"").clubId();clubs.assign(userId,activeClub);
            var before=asManager(()->events.create(valid()));var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.executeWithoutResult(status->{
                    if(scenario.startsWith("disable"))clubs.disable(activeClub);else clubs.assign(userId,clubId);
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->asManager(()->editor.edit(before.eventId(),valid().put("title","must reject"),PendingEventEditService.editToken(before))));
                    confirmLockWait(scenario,owner,connection,pending[0],scenario.startsWith("disable")?"club":"app_user",scenario.startsWith("disable")?activeClub:userId);
                });
                var failure=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS));
                if(scenario.startsWith("disable"))assertEquals("CLUB_DISABLED",assertInstanceOf(ClubFailure.class,failure.getCause()).code());else assertInstanceOf(ResourceNotFoundException.class,failure.getCause());
                assertEquals("X",jdbc.queryForObject("SELECT title FROM club_event WHERE event_id=?",String.class,before.eventId()));
            } finally {stop(pool);}
        }
    }

    @Test void twoConcurrentEditorsUsingSameSnapshotHaveOneWinner() throws Exception {
        var before=asManager(()->events.create(valid()));String token=PendingEventEditService.editToken(before);
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            var winner=asManager(()->tx.execute(status->{
                var saved=editor.edit(before.eventId(),valid().put("title","first editor").put("content","first content").put("capacity",5),token);
                long owner=connectionId();
                pending[0]=submitWaiting(pool,connection,()->asManager(()->editor.edit(before.eventId(),valid().put("title","second editor").put("content","second content").put("capacity",8),token)));
                confirmLockWait("edit-before-edit",owner,connection,pending[0],"club_event",before.eventId());return saved;
            }));
            var failure=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS));
            assertInstanceOf(PendingEventConflict.class,failure.getCause());
            assertEquals(winner,asManager(()->events.read(before.eventId())),"不能混合两次编辑的字段");
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
        } finally {stop(pool);}
    }
    @Test void deadlineReachedDuringClubLockWaitRejectsWithoutWriting() throws Exception {
        var before=asManager(()->events.create(valid()));String token=PendingEventEditService.editToken(before);
        Instant deadline=BusinessTime.normalize(NOW).plusMillis(1);
        var input=valid().put("title","must reject after waiting").put("deadline",deadline.toString());
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            tx.executeWithoutResult(status->{
                jdbc.queryForObject("SELECT club_id FROM club WHERE club_id=? FOR UPDATE",Long.class,clubId);
                long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->asManager(()->editor.edit(before.eventId(),input,token)));
                confirmLockWait("deadline-during-edit-wait",owner,connection,pending[0],"club",clubId);
                clock.value=deadline.plusNanos(999999);
            });
            var failure=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS));
            assertTrue(assertInstanceOf(EventInputFailure.class,failure.getCause()).fields().containsKey("deadline"));
            assertEquals(before,asManager(()->events.read(before.eventId())));
        } finally {clock.value=NOW;stop(pool);}
    }

    static long connectionId() { return jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class); }

    static <T> Future<T> submitWaiting(ExecutorService pool,CompletableFuture<Long> connection,Supplier<T> action) {
        return pool.submit(()->{
            try {
                return tx.execute(status->{
                    connection.complete(connectionId());
                    return action.get();
                });
            } catch(RuntimeException | Error failure) {
                connection.completeExceptionally(failure);
                throw failure;
            }
        });
    }

    static void confirmLockWait(String scenario,long owner,CompletableFuture<Long> connection,
                                Future<?> waiter,String table,long key) {
        try {
            long waiting=connection.get(10,TimeUnit.SECONDS);
            assertNotEquals(owner,waiting,"观测连接必须来自另一事务");
            long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            while(System.nanoTime()<limit) {
                var rows=lockWaitRows(owner,waiting,table,key);
                if(!rows.isEmpty()) {
                    assertEquals(1,rows.size(),"必须精确匹配本次主键锁依赖");
                    assertFalse(waiter.isDone(),"放锁前等待事务必须仍未结束");
                    // 反向连接和其他主键不能被同一观测查询误认为本次等待。
                    assertTrue(lockWaitRows(waiting,owner,table,key).isEmpty());
                    assertTrue(lockWaitRows(owner,waiting,table,key+1).isEmpty());
                    var evidence=rows.get(0);
                    evidence.put("scenario",scenario);
                    evidence.put("expected_key",key);
                    evidence.put("confirmed_before_owner_commit",true);
                    evidence.put("waiter_incomplete_when_observed",true);
                    evidence.put("mismatched_connection_and_key_rejected",true);
                    System.out.println("EVENT_CREATION_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
                    return;
                }
                if(waiter.isDone()) {
                    waiter.get();
                    fail("等待者已结束但没有观测到本次主键锁等待");
                }
                // 只为观测轮询让出时间，不以固定睡眠证明锁已发生。
                Thread.sleep(20);
            }
            fail("未观测到指定等待连接被指定持锁连接阻塞在指定主键；本用例失败");
        } catch(InterruptedException failure) {
            Thread.currentThread().interrupt();throw new AssertionError("锁等待观测被中断",failure);
        } catch(Exception failure) { throw new AssertionError("锁等待观测失败",failure); }
    }

    static List<Map<String,Object>> lockWaitRows(long owner,long waiting,String table,long key) {
        return observer.queryForList("""
            SELECT requester.PROCESSLIST_ID AS waiting_connection,
                   blocker.PROCESSLIST_ID AS blocking_connection,
                   requested.OBJECT_SCHEMA AS object_schema,
                   requested.OBJECT_NAME AS object_name,
                   requested.INDEX_NAME AS index_name,
                   requested.LOCK_TYPE AS lock_type,
                   requested.LOCK_DATA AS record_key,
                   held.LOCK_DATA AS blocking_record_key,
                   requested.LOCK_MODE AS waiting_mode,
                   held.LOCK_MODE AS blocking_mode,
                   requested.LOCK_STATUS AS waiting_status,
                   held.LOCK_STATUS AS blocking_status
            FROM performance_schema.data_lock_waits waits
            JOIN performance_schema.threads requester ON requester.THREAD_ID=waits.REQUESTING_THREAD_ID
            JOIN performance_schema.threads blocker ON blocker.THREAD_ID=waits.BLOCKING_THREAD_ID
            JOIN performance_schema.data_locks requested
              ON requested.ENGINE=waits.ENGINE AND requested.ENGINE_LOCK_ID=waits.REQUESTING_ENGINE_LOCK_ID
            JOIN performance_schema.data_locks held
              ON held.ENGINE=waits.ENGINE AND held.ENGINE_LOCK_ID=waits.BLOCKING_ENGINE_LOCK_ID
            WHERE requester.PROCESSLIST_ID=? AND blocker.PROCESSLIST_ID=?
              AND requested.OBJECT_SCHEMA=? AND held.OBJECT_SCHEMA=?
              AND requested.OBJECT_NAME=? AND held.OBJECT_NAME=?
              AND requested.INDEX_NAME='PRIMARY' AND held.INDEX_NAME='PRIMARY'
              AND requested.LOCK_TYPE='RECORD' AND held.LOCK_TYPE='RECORD'
              AND requested.LOCK_DATA=? AND held.LOCK_DATA=?
              AND requested.LOCK_STATUS='WAITING' AND held.LOCK_STATUS='GRANTED'
            """,waiting,owner,schema,schema,table,table,Long.toString(key),Long.toString(key));
    }

    static void stop(ExecutorService pool) throws InterruptedException {
        pool.shutdownNow();
        assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS),"等待线程应已结束，不遗留后台事务");
    }
}
