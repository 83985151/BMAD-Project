package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.registration.application.*;
import cn.edu.club.registration.domain.RegistrationFacts;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.club.registration.application.StudentCancellationEligibilityService.Reason.*;

/** 真实MySQL内部服务验收；可信SecurityContext夹具，不冒充HTTP/Session或真实取消动作。 */
@EnabledIfEnvironmentVariable(named="EVENT_CREATION_MYSQL_TEST",matches="true")
class StudentCancellationEligibilityMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc,observer; static String schema;
    static StudentCancellationEligibilityService eligibility;
    static EventRegistrationClosureService closure;
    static RegistrationWriteService registration;
    static TransactionTemplate tx; static TestClock clock;
    static long student,other,manager,admin,club;
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123999999Z");
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(UUID.randomUUID().toString());
    static class TestClock extends Clock {
        volatile Instant value=NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){return value;}
    }
    @Configuration @EnableTransactionManagement static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean CurrentUserProvider users(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider users){return new AccessAuthorizer(users);}
        @Bean TestClock clock(){return new TestClock();}
        @Bean BusinessTime time(TestClock clock){return new BusinessTime(clock);}
        @Bean JdbcEventRegistrationAccess events(JdbcTemplate jdbc){return new JdbcEventRegistrationAccess(jdbc);}
        @Bean JdbcRegistrationRepository registrations(JdbcTemplate jdbc){return new JdbcRegistrationRepository(jdbc);}
        @Bean ClubRepository clubs(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubService(ClubRepository clubs){return new ClubService(clubs);}
        @Bean EventCreationRepository eventRepository(JdbcTemplate jdbc){return new EventCreationRepository(jdbc);}
        @Bean EventRegistrationClosureService closure(EventCreationRepository events,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new EventRegistrationClosureService(events,clubs,access,time);}
        @Bean RegistrationWriteService registration(EventRegistrationAccess events,BusinessTime time,JdbcRegistrationRepository records,ClubService clubs){return new RegistrationWriteService(events,time,records,clubs);}
        @Bean StudentCancellationEligibilityService eligibility(AccessAuthorizer access,EventRegistrationAccess events,JdbcRegistrationRepository records,BusinessTime time){return new StudentCancellationEligibilityService(access,events,records,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许独立本机测试库");
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
        schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        Flyway.configure().dataSource(context.getBean(DriverManagerDataSource.class)).load().migrate();
        assertEquals("1,2,3,4,5,6,7,8,9",jdbc.queryForObject("SELECT GROUP_CONCAT(version ORDER BY installed_rank) FROM flyway_schema_history WHERE success=1",String.class));
        observer=new JdbcTemplate(new DriverManagerDataSource(url.replace("/"+schema+"?","/performance_schema?")+"&connectTimeout=2000&socketTimeout=2000",System.getenv("CLUB_MANAGEMENT_OBSERVER_USER"),System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD")));observer.setQueryTimeout(2);
        assertEquals("performance_schema",observer.queryForObject("SELECT DATABASE()",String.class));
        eligibility=context.getBean(StudentCancellationEligibilityService.class);closure=context.getBean(EventRegistrationClosureService.class);registration=context.getBean(RegistrationWriteService.class);clock=context.getBean(TestClock.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){SecurityContextHolder.clearContext();if(context!=null)context.close();}
    @BeforeEach void seed(){
        SecurityContextHolder.clearContext();clock.value=NOW;
        for(String table:List.of("registration_request","registration_history","registration_current","registration_queue","event_cancellation_history","event_review_history","club_event","club_organizer","club","app_user"))jdbc.update("DELETE FROM "+table);
        student=user("student","STUDENT");other=user("other","STUDENT");manager=user("manager","CLUB_MANAGER");admin=user("admin","ADMIN");
        jdbc.update("INSERT INTO club(name) VALUES ('Eligibility fixture')");club=jdbc.queryForObject("SELECT club_id FROM club",Long.class);
        jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (?,?)",manager,club);
    }
    long user(String name,String role){jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,?)",name,HASH,role);return jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",Long.class,name);}
    long event(){
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity,title,content,location,starts_at,created_at) VALUES (?,'PUBLISHED','2030-01-02',2,'Eligibility fixture','content','room','2030-01-03','2029-01-01')",club);
        return jdbc.queryForObject("SELECT MAX(event_id) FROM club_event",Long.class);
    }
    void record(long event,long owner,String state){
        jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,3,7,?,'2029-01-01',9)",event,owner,state);
        long id=jdbc.queryForObject("SELECT registration_id FROM registration_current WHERE event_id=? AND user_id=?",Long.class,event,owner);
        jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at) VALUES (?,?,'REGISTER',?,'REAPPLY','CANCELLED',2,6,?,3,'2029-01-01')",owner,event,JdbcRegistrationRepository.requestBytes("fixture-"+id),id);
        jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason) VALUES (?,3,7,'REAPPLY','CANCELLED',?,'2029-01-01',?,9,'noninitial-isolated-fixture')",id,state,owner);
        jdbc.update("INSERT INTO registration_queue(event_id,last_seq) VALUES (?,77)",event);
    }
    static <T>T as(long id,UserRole role,Supplier<T> action){
        var previous=SecurityContextHolder.getContext().getAuthentication();var principal=new AuthenticatedUser(id,"trusted-fixture","",role,AccountStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    Map<String,Object> snapshot(){
        Map<String,Object> data=new LinkedHashMap<>();
        for(String table:List.of("club_event","event_review_history","event_cancellation_history","registration_current","registration_history","registration_request","registration_queue")){
            var rows=jdbc.queryForList("SELECT * FROM "+table+" ORDER BY 1,2");for(var row:rows)row.replaceAll((k,v)->v instanceof byte[] bytes?HexFormat.of().formatHex(bytes):v);data.put(table,rows);
        }
        return data;
    }
    StudentCancellationEligibilityService.Result check(long event,boolean expected,StudentCancellationEligibilityService.Reason reason){
        var before=snapshot();var result=as(student,UserRole.STUDENT,()->eligibility.evaluate(event));
        assertEquals(expected,result.eligible());assertEquals(reason,result.reason());assertEquals(BusinessTime.normalize(clock.value),result.evaluatedAt());assertEquals(before,snapshot());
        decisionEvidence("matrix",event,result);
        return result;
    }
    void decisionEvidence(String scenario,long event,StudentCancellationEligibilityService.Result result){
        var activity=jdbc.queryForMap("SELECT lifecycle,registration_closed,deadline FROM club_event WHERE event_id=?",event);
        var current=jdbc.queryForList("SELECT state FROM registration_current WHERE event_id=? AND user_id=?",event,student);
        var evidence=new LinkedHashMap<String,Object>();evidence.put("scenario",scenario);evidence.put("eventId",event);evidence.put("trustedStudentId",student);evidence.put("eligible",result.eligible());evidence.put("reason",result.reason().name());evidence.put("evaluatedAt",result.evaluatedAt().toString());evidence.put("sevenTablesUnchanged",true);evidence.put("ownState",current.isEmpty()?"ABSENT":current.get(0).get("state"));evidence.put("lifecycle",activity.get("lifecycle"));evidence.put("registrationClosed",activity.get("registration_closed"));evidence.put("deadlineUtc",activity.get("deadline").toString()+"Z");
        try{System.out.println("ELIGIBILITY_RESULT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));}catch(Exception failure){throw new AssertionError(failure);}
    }
    @Test void closingRejectsNewRegistrationButPreservesAllOwnParticipatingEligibility(){
        for(String state:List.of("EFFECTIVE","PROMOTED","WAITLISTED")){
            long event=event();record(event,student,state);check(event,true,ELIGIBLE);
            var original=snapshot();var eventBefore=context.getBean(EventCreationRepository.class).find(event,club).orElseThrow();
            var closed=as(manager,UserRole.CLUB_MANAGER,()->closure.close(event,new ObjectMapper().createObjectNode(),PendingEventEditService.editToken(eventBefore)));
            assertTrue(closed.event().registrationClosed());
            var after=snapshot();for(String table:original.keySet())if(!table.equals("club_event"))assertEquals(original.get(table),after.get(table));
            check(event,true,ELIGIBLE);
            var rejected=registration.register(new RegistrationWriteService.Command(other,event,new RegistrationFacts.Request("new-"+event,RegistrationFacts.Preconditions.absent())));
            assertTrue(rejected.decision().orElseThrow().reasons().contains(cn.edu.club.registration.domain.RegistrationDecision.Reason.REGISTRATION_CLOSED));
            assertEquals(after,snapshot());
            try{System.out.println("ELIGIBILITY_CLOSURE_SNAPSHOT="+new ObjectMapper().findAndRegisterModules().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).writeValueAsString(Map.of("state",state,"beforeClosure",original,"afterClosure",after)));}catch(Exception failure){throw new AssertionError(failure);}
        }
    }
    @Test void deadlineUsesServerUtcMillisIncludingEqualityAndNanosecondEdges(){
        long event=event();record(event,student,"WAITLISTED");jdbc.update("UPDATE club_event SET registration_closed=TRUE WHERE event_id=?",event);
        var previousZone=TimeZone.getDefault();
        try{
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            jdbc.update("UPDATE club_event SET deadline='2030-01-02 00:00:00.987' WHERE event_id=?",event);
            Instant deadline=Instant.parse("2030-01-02T00:00:00.987Z");
            clock.value=deadline.minusNanos(1);check(event,true,ELIGIBLE);
            for(Instant now:List.of(deadline,deadline.plusNanos(1),deadline.plusMillis(1))){clock.value=now;check(event,false,DEADLINE_REACHED);}
        }finally{TimeZone.setDefault(previousZone);}
    }
    @Test void cancelledPendingRejectedAndUnknownActivitiesNeverGrantEligibility(){
        long event=event();record(event,student,"EFFECTIVE");
        for(String state:List.of("CANCELLED","PENDING_REVIEW","REJECTED","UNKNOWN"))for(boolean closed:List.of(false,true)){
            jdbc.update("UPDATE club_event SET lifecycle=?,registration_closed=? WHERE event_id=?",state,closed,event);check(event,false,EVENT_NOT_PUBLISHED);
        }
    }
    @Test void absentOtherUserOtherEventCancelledAndInvalidatedRecordsDoNotGrantEligibility(){
        long event=event();record(event,other,"WAITLISTED");check(event,false,NO_CANCELLABLE_REGISTRATION);
        long ownEvent=event();record(ownEvent,student,"EFFECTIVE");check(event,false,NO_CANCELLABLE_REGISTRATION);check(ownEvent,true,ELIGIBLE);
        for(String state:List.of("CANCELLED","EVENT_INVALIDATED")){
            jdbc.update("UPDATE registration_current SET state=? WHERE event_id=? AND user_id=?",state,ownEvent,student);check(ownEvent,false,NO_CANCELLABLE_REGISTRATION);
        }
    }
    @Test void disabledClubDoesNotReuseNewRegistrationGate(){
        long event=event();record(event,student,"PROMOTED");jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=?",club);
        for(boolean closed:List.of(false,true)){jdbc.update("UPDATE club_event SET registration_closed=? WHERE event_id=?",closed,event);check(event,true,ELIGIBLE);}
    }
    @Test void anonymousAndWrongRolesCannotProbeEligibility(){
        long event=event();record(event,student,"EFFECTIVE");var before=snapshot();
        assertThrows(AuthenticationCredentialsNotFoundException.class,()->eligibility.evaluate(event));
        var principal=new AuthenticatedUser(student,"trusted-fixture","",UserRole.STUDENT,AccountStatus.ACTIVE);
        for(var authentication:List.of(new UsernamePasswordAuthenticationToken(principal,null),new UsernamePasswordAuthenticationToken("untrusted-principal",null,List.of()))){
            SecurityContextHolder.getContext().setAuthentication(authentication);
            try{assertThrows(AuthenticationCredentialsNotFoundException.class,()->eligibility.evaluate(event));}finally{SecurityContextHolder.clearContext();}
        }
        for(UserRole role:List.of(UserRole.CLUB_MANAGER,UserRole.ADMIN))assertThrows(org.springframework.security.access.AccessDeniedException.class,()->as(role==UserRole.ADMIN?admin:manager,role,()->eligibility.evaluate(event)));
        assertEquals(before,snapshot());
    }
    @Test void missingEventAndIncompatibleAmbientTransactionsFailWithoutWrites(){
        long event=event();record(event,student,"EFFECTIVE");var before=snapshot();
        assertThrows(EventNotFoundException.class,()->as(student,UserRole.STUDENT,()->eligibility.evaluate(Long.MAX_VALUE)));
        for(boolean readOnly:List.of(true,false)){
            var outer=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));outer.setReadOnly(readOnly);outer.setIsolationLevel(readOnly?java.sql.Connection.TRANSACTION_READ_COMMITTED:java.sql.Connection.TRANSACTION_REPEATABLE_READ);
            assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->outer.execute(status->as(student,UserRole.STUDENT,()->eligibility.evaluate(event))));
        }
        assertEquals(before,snapshot());
    }
    @Test void waitingForActivityLockRechecksDeadlineAfterOwnerCommit() throws Exception {waitingCase("deadline-before-eligibility");}
    @Test void waitingForActivityLockRechecksCommittedCancellation() throws Exception {waitingCase("cancel-before-eligibility");}
    @Test void waitingForActivityLockRechecksChangedOwnRegistration() throws Exception {waitingCase("current-before-eligibility");}
    void waitingCase(String scenario) throws Exception {
        long event=event();record(event,student,"EFFECTIVE");var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();
        @SuppressWarnings("unchecked") Future<StudentCancellationEligibilityService.Result>[] pending=new Future[1];
        try{
            tx.execute(status->{
                jdbc.queryForObject("SELECT event_id FROM club_event WHERE event_id=? FOR UPDATE",Long.class,event);long owner=connectionId();
                if(scenario.startsWith("cancel-"))jdbc.update("UPDATE club_event SET lifecycle='CANCELLED' WHERE event_id=?",event);
                if(scenario.startsWith("current-"))jdbc.update("UPDATE registration_current SET state='CANCELLED' WHERE event_id=? AND user_id=?",event,student);
                pending[0]=submitWaiting(pool,connection,()->as(student,UserRole.STUDENT,()->eligibility.evaluate(event)));
                confirmLockWait(scenario,owner,connection,pending[0],"club_event",event);
                if(scenario.startsWith("deadline-"))clock.value=Instant.parse("2030-01-02T00:00:00Z");return null;
            });
            var afterOwner=snapshot();var result=pending[0].get(10,TimeUnit.SECONDS);
            assertFalse(result.eligible());assertEquals(scenario.startsWith("cancel-")?EVENT_NOT_PUBLISHED:scenario.startsWith("current-")?NO_CANCELLABLE_REGISTRATION:DEADLINE_REACHED,result.reason());assertEquals(BusinessTime.normalize(clock.value),result.evaluatedAt());assertEquals(afterOwner,snapshot());decisionEvidence(scenario,event,result);
        }finally{stop(pool);}
    }
    @Test void eligibilityJoinsAndRetainsCallersTransactionUntilOuterCommit() throws Exception {
        long event=event();record(event,student,"EFFECTIVE");var before=snapshot();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();
        @SuppressWarnings("unchecked") Future<StudentCancellationEligibilityService.Result>[] pending=new Future[1];
        try{
            tx.execute(status->{
                long owner=connectionId();var result=as(student,UserRole.STUDENT,()->eligibility.evaluate(event));assertTrue(result.eligible());assertEquals(owner,connectionId());
                pending[0]=submitWaiting(pool,connection,()->as(student,UserRole.STUDENT,()->eligibility.evaluate(event)));
                confirmLockWait("outer-transaction-retains-lock",owner,connection,pending[0],"club_event",event);return null;
            });
            var result=pending[0].get(10,TimeUnit.SECONDS);assertTrue(result.eligible());assertEquals(before,snapshot());decisionEvidence("outer-transaction-retains-lock",event,result);
        }finally{stop(pool);}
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
                    System.out.println("STUDENT_CANCELLATION_ELIGIBILITY_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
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
