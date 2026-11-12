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

@EnabledIfEnvironmentVariable(named="EVENT_CAPACITY_MYSQL_TEST",matches="true")
class EventCapacityMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc, observer; static String schema; static ClubService clubs; static EventCreationService events;
    static PendingEventEditService editor; static EventCapacityService capacity; static TestOnlyCapacityAdapter adapter; static TransactionTemplate tx; static long userId, clubId; static ProbeClock clock;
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
        @Bean TestOnlyCapacityAdapter adapter(JdbcTemplate jdbc){return new TestOnlyCapacityAdapter(jdbc);}
        @Bean EventCapacityService capacity(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time,TestOnlyCapacityAdapter adapter){return new EventCapacityService(repo,clubs,access,time,List.of(adapter));}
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
        editor=context.getBean(PendingEventEditService.class);capacity=context.getBean(EventCapacityService.class);adapter=context.getBean(TestOnlyCapacityAdapter.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        clock.probe=()->{};clock.value=NOW;adapter.fail=false;adapter.badReturn=false;adapter.mutateCore=false;adapter.mismatchedCount=false;adapter.calls=0;jdbc.update("DELETE FROM registration_request");jdbc.update("DELETE FROM registration_history");jdbc.update("DELETE FROM registration_current");jdbc.update("DELETE FROM registration_queue");jdbc.update("DELETE FROM club_organizer");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");jdbc.update("DELETE FROM app_user");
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
    /** TEST ONLY: SQL fixture for B's atomicity checks. This is not C's production queue service. */
    static class TestOnlyCapacityAdapter implements RegistrationCapacitySupport {
        final JdbcTemplate jdbc; boolean fail, badReturn, mutateCore, mismatchedCount; int calls;
        TestOnlyCapacityAdapter(JdbcTemplate jdbc){this.jdbc=jdbc;}
        void boundary(){
            assertTrue(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly());
            jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) c->{assertFalse(c.getAutoCommit());assertEquals(java.sql.Connection.TRANSACTION_READ_COMMITTED,c.getTransactionIsolation());return null;});
        }
        public int occupied(long eventId){boundary();return jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE event_id=? AND state IN ('EFFECTIVE','PROMOTED')",Integer.class,eventId);}
        public int promoteWaitlisted(long eventId,Instant time){
            boundary();calls++;
            int room=jdbc.queryForObject("SELECT capacity FROM club_event WHERE event_id=?",Integer.class,eventId)-occupied(eventId);
            var ids=jdbc.queryForList("SELECT registration_id FROM registration_current WHERE event_id=? AND state='WAITLISTED' ORDER BY wait_seq,registration_id LIMIT ? FOR UPDATE",Long.class,eventId,room);
            for(long id:ids){
                jdbc.update("UPDATE registration_current SET state='PROMOTED',version_no=version_no+1 WHERE registration_id=?",id);
                jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,wait_seq) SELECT registration_id,round_no,version_no,'PROMOTE','WAITLISTED','PROMOTED',?,wait_seq FROM registration_current WHERE registration_id=?",LocalDateTime.ofInstant(time,ZoneOffset.UTC),id);
            }
            if(fail)throw new IllegalStateException("TEST ONLY promotion failure after SQL");
            if(mutateCore)jdbc.update("UPDATE club_event SET title='TEST ONLY forbidden mutation' WHERE event_id=?",eventId);
            if(mismatchedCount)return ids.size()+1; // Plausible count within room, inconsistent with real post-SQL occupancy.
            return badReturn?-1:ids.size();
        }
    }
    EventCreationRepository.Event published(){
        var event=asManager(()->events.create(valid()));
        jdbc.update("UPDATE club_event SET lifecycle='PUBLISHED' WHERE event_id=?",event.eventId());return asManager(()->events.read(event.eventId()));
    }
    EventCapacityService.Snapshot adjust(EventCreationRepository.Event event,int value){return asManager(()->capacity.adjust(event.eventId(),new ObjectMapper().createObjectNode().put("capacity",value),PendingEventEditService.editToken(event)));}
    void registration(long eventId,String state,int sequence){
        String username="student-"+sequence;
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,'STUDENT')",username,HASH);
        long user=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",Long.class,username);
        jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,1,1,?,?,?)",eventId,user,state,LocalDateTime.ofInstant(BusinessTime.normalize(NOW),ZoneOffset.UTC),state.equals("WAITLISTED")?sequence:null);
    }
    @Test void realOccupiedIncludesPromotedAndOnlyCapacityChanges(){
        var before=published();registration(before.eventId(),"EFFECTIVE",1);registration(before.eventId(),"PROMOTED",2);
        assertEquals(2,asManager(()->capacity.read(before.eventId())).occupied());
        assertThrows(EventInputFailure.class,()->adjust(before,1));
        var after=adjust(before,2);assertEquals(2,after.occupied());assertEquals(0,after.remaining());assertEquals(0,adapter.calls);
        var row=asManager(()->events.read(before.eventId()));assertEquals(before.eventId(),row.eventId());assertEquals(before.clubId(),row.clubId());assertEquals(before.title(),row.title());assertEquals(before.content(),row.content());assertEquals(before.location(),row.location());assertEquals(before.deadline(),row.deadline());assertEquals(before.startsAt(),row.startsAt());assertEquals(before.createdAt(),row.createdAt());assertEquals(before.lifecycle(),row.lifecycle());assertEquals(before.registrationClosed(),row.registrationClosed());assertEquals(before.publicCancellationReason(),row.publicCancellationReason());
    }
    @Test void testOnlyPromotionAndHistoryCommitTogether(){
        var before=published();registration(before.eventId(),"EFFECTIVE",1);registration(before.eventId(),"PROMOTED",2);registration(before.eventId(),"WAITLISTED",4);registration(before.eventId(),"WAITLISTED",3);registration(before.eventId(),"WAITLISTED",5);
        var after=adjust(before,4);assertEquals(4,after.occupied());assertEquals(1,adapter.calls);
        assertEquals(List.of(3L,4L),jdbc.queryForList("SELECT wait_seq FROM registration_current WHERE state='PROMOTED' AND wait_seq IS NOT NULL ORDER BY wait_seq",Long.class));
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='PROMOTE'",Integer.class));
        assertEquals(LocalDateTime.ofInstant(BusinessTime.normalize(NOW),ZoneOffset.UTC),jdbc.queryForObject("SELECT MIN(occurred_at) FROM registration_history",LocalDateTime.class));
    }
    @Test void closedExpansionNoopAndShrinkPreserveQueue(){
        var before=published();jdbc.update("UPDATE club_event SET registration_closed=TRUE WHERE event_id=?",before.eventId());var closed=asManager(()->events.read(before.eventId()));
        registration(closed.eventId(),"WAITLISTED",1);adjust(closed,5);var latest=asManager(()->events.read(before.eventId()));adjust(latest,5);adjust(latest,1);
        assertEquals(0,adapter.calls);assertTrue(asManager(()->events.read(latest.eventId())).registrationClosed());assertEquals("WAITLISTED",jdbc.queryForObject("SELECT state FROM registration_current",String.class));
    }
    @Test void collaborationExceptionAndInvalidReturnRollBackCapacityRegistrationAndHistory(){
        var before=published();registration(before.eventId(),"WAITLISTED",1);
        var registrationsBefore=jdbc.queryForList("SELECT * FROM registration_current ORDER BY registration_id");
        var historyBefore=jdbc.queryForList("SELECT * FROM registration_history ORDER BY history_id");
        Runnable assertRolledBack=()->{
            assertEquals(before,asManager(()->events.read(before.eventId())),"Capacity and every protected event field must roll back");
            assertEquals(registrationsBefore,jdbc.queryForList("SELECT * FROM registration_current ORDER BY registration_id"),"Registration state, round and version must roll back");
            assertEquals(historyBefore,jdbc.queryForList("SELECT * FROM registration_history ORDER BY history_id"),"Promotion history must roll back");
        };
        adapter.fail=true;assertThrows(IllegalStateException.class,()->adjust(before,4));assertRolledBack.run();
        adapter.fail=false;adapter.badReturn=true;assertThrows(EventCapacityService.Failure.class,()->adjust(before,4));assertRolledBack.run();
        adapter.badReturn=false;adapter.mutateCore=true;
        var coreFailure=assertThrows(EventCapacityService.Failure.class,()->adjust(before,4));
        assertEquals("EVENT_CAPACITY_CONFLICT",coreFailure.code());assertTrue(coreFailure.getMessage().contains("活动其他字段"));assertRolledBack.run();
        adapter.mutateCore=false;adapter.mismatchedCount=true;
        var occupiedFailure=assertThrows(EventCapacityService.Failure.class,()->adjust(before,4));
        assertEquals("EVENT_CAPACITY_CONFLICT",occupiedFailure.code());assertTrue(occupiedFailure.getMessage().contains("占额与递补结果不一致"));assertRolledBack.run();
    }
    @Test void lifecycleDeadlineAndCurrentOwnershipRejectWithoutWriting(){
        var before=published();
        for(String state:List.of("PENDING_REVIEW","REJECTED","CANCELLED","UNKNOWN")){
            jdbc.update("UPDATE club_event SET lifecycle=? WHERE event_id=?",state,before.eventId());var latest=asManager(()->events.read(before.eventId()));assertThrows(EventCapacityService.Failure.class,()->adjust(latest,4));assertEquals(3,jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));
        }
        jdbc.update("UPDATE club_event SET lifecycle='PUBLISHED' WHERE event_id=?",before.eventId());clock.value=before.deadline();assertThrows(EventCapacityService.Failure.class,()->adjust(before,4));clock.value=NOW;
        clubs.disable(clubId);assertFalse(asManager(()->capacity.read(before.eventId())).adjustable());assertThrows(ClubFailure.class,()->adjust(before,4));
        long other=clubs.create("Other","").clubId();clubs.assign(userId,other);assertThrows(ResourceNotFoundException.class,()->adjust(before,4));clubs.assign(userId,null);assertThrows(ClubFailure.class,()->adjust(before,4));assertEquals(3,jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));
    }
    @Test void waitingCapacityChecksLatestRealOccupiedEvenWithUnchangedEventToken() throws Exception {
        var before=published();registration(before.eventId(),"EFFECTIVE",1);var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try{
            tx.executeWithoutResult(status->{jdbc.queryForObject("SELECT event_id FROM club_event WHERE event_id=? FOR UPDATE",Long.class,before.eventId());registration(before.eventId(),"PROMOTED",2);long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->adjust(before,1));confirmLockWait("registration-before-capacity",owner,connection,pending[0],"club_event",before.eventId());});
            assertInstanceOf(EventInputFailure.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());assertEquals(3,jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));
        }finally{stop(pool);}
    }
    @Test void concurrentCapacityRequestsWithSameSnapshotHaveOneWinner() throws Exception {
        var before=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try{
            asManager(()->tx.execute(status->{adjust(before,4);long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->adjust(before,5));confirmLockWait("capacity-before-capacity",owner,connection,pending[0],"club_event",before.eventId());return null;}));
            assertInstanceOf(EventCapacityService.Failure.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());assertEquals(4,jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));
        }finally{stop(pool);}
    }
    @Test void latestCloseAndCancellationAreObservedAfterEventLockWait() throws Exception {
        for(String state:List.of("closed","cancelled")){
            var before=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try{
                tx.executeWithoutResult(status->{
                    jdbc.update(state.equals("closed")?"UPDATE club_event SET registration_closed=TRUE WHERE event_id=?":"UPDATE club_event SET lifecycle='CANCELLED' WHERE event_id=?",before.eventId());
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->adjust(before,5));confirmLockWait(state+"-before-capacity",owner,connection,pending[0],"club_event",before.eventId());
                });
                assertInstanceOf(EventCapacityService.Failure.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
                assertEquals(3,jdbc.queryForObject("SELECT capacity FROM club_event WHERE event_id=?",Integer.class,before.eventId()));assertEquals(0,adapter.calls);
            }finally{stop(pool);}
        }
    }
    @Test void waitingCapacityUsesLatestClubAssignmentAndDeadline() throws Exception {
        for(String scenario:List.of("disable","reassign","deadline")){
            // Restore a fresh active assignment for each isolated lock competition.
            if(!scenario.equals("disable")){long fresh=clubs.create("Club-"+scenario,"").clubId();clubs.assign(userId,fresh);}
            var before=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try{
                tx.executeWithoutResult(status->{
                    if(scenario.equals("disable"))clubs.disable(before.clubId());
                    else if(scenario.equals("reassign"))clubs.assign(userId,null);
                    else jdbc.queryForObject("SELECT club_id FROM club WHERE club_id=? FOR UPDATE",Long.class,before.clubId());
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->adjust(before,5));confirmLockWait(scenario+"-before-capacity",owner,connection,pending[0],scenario.equals("reassign")?"app_user":"club",scenario.equals("reassign")?userId:before.clubId());
                    if(scenario.equals("deadline"))clock.value=before.deadline().plusNanos(999999);
                });
                var cause=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause();
                if(scenario.equals("deadline"))assertInstanceOf(EventCapacityService.Failure.class,cause);else assertInstanceOf(ClubFailure.class,cause);
                assertEquals(3,jdbc.queryForObject("SELECT capacity FROM club_event WHERE event_id=?",Integer.class,before.eventId()));
            }finally{clock.value=NOW;stop(pool);}
        }
    }
    @Test void capacityCommitSerializesLaterRegistrationSqlFixture() throws Exception {
        var before=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try{
            asManager(()->tx.execute(status->{
                adjust(before,4);long owner=connectionId();
                pending[0]=submitWaiting(pool,connection,()->{
                    // TEST ONLY student registration SQL fixture; no C production submission is invoked.
                    int latest=jdbc.queryForObject("SELECT capacity FROM club_event WHERE event_id=? FOR UPDATE",Integer.class,before.eventId());
                    assertEquals(4,latest);registration(before.eventId(),"EFFECTIVE",1);return null;
                });
                confirmLockWait("capacity-before-registration",owner,connection,pending[0],"club_event",before.eventId());return null;
            }));
            pending[0].get(10,TimeUnit.SECONDS);assertEquals(4,jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='EFFECTIVE'",Integer.class));
        }finally{stop(pool);}
    }
    @Test void transactionBoundaryRejectsAbsentReadOnlyAndWrongIsolation(){
        var before=published();var repo=context.getBean(EventCreationRepository.class);
        var direct=new EventCapacityService(repo,clubs,context.getBean(AccessAuthorizer.class),context.getBean(BusinessTime.class),List.of(adapter));
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->asManager(()->direct.read(before.eventId())));
        for(int isolation:List.of(java.sql.Connection.TRANSACTION_REPEATABLE_READ,java.sql.Connection.TRANSACTION_READ_COMMITTED)){
            var invalid=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));invalid.setIsolationLevel(isolation);invalid.setReadOnly(isolation==java.sql.Connection.TRANSACTION_READ_COMMITTED);
            assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->asManager(()->invalid.execute(status->direct.read(before.eventId()))));
        }
        assertEquals(before,asManager(()->events.read(before.eventId())));
    }
    @Test void unavailableAndAmbiguousAdaptersNeverWriteEvenWithActualRegistrations(){
        var before=published();registration(before.eventId(),"PROMOTED",1);
        for(var adapters:List.of(List.<RegistrationCapacitySupport>of(),List.<RegistrationCapacitySupport>of(adapter,adapter))){
            var direct=new EventCapacityService(context.getBean(EventCreationRepository.class),clubs,context.getBean(AccessAuthorizer.class),context.getBean(BusinessTime.class),adapters);
            var read=asManager(()->tx.execute(status->direct.read(before.eventId())));assertNull(read.occupied());assertNull(read.remaining());assertFalse(read.registrationCapacityReady());
            var failure=assertThrows(EventCapacityService.Failure.class,()->asManager(()->tx.execute(status->direct.adjust(before.eventId(),new ObjectMapper().createObjectNode().put("capacity",4),PendingEventEditService.editToken(before)))));
            assertEquals("REGISTRATION_CAPACITY_NOT_READY",failure.code());assertEquals(before,asManager(()->events.read(before.eventId())));
        }
        assertEquals("PROMOTED",jdbc.queryForObject("SELECT state FROM registration_current",String.class));assertEquals(0,adapter.calls);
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
                    System.out.println("EVENT_CAPACITY_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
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
