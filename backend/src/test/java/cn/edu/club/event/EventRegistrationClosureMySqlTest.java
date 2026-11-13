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
class EventRegistrationClosureMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc, observer; static String schema; static ClubService clubs; static EventCreationService events;
    static EventRegistrationClosureService closure; static cn.edu.club.registration.application.RegistrationWriteService registration; static long studentId;
    static EventReviewService reviewer; static RejectedEventResubmitService resubmitter; static long adminId, secondAdminId;
    static PendingEventEditService editor; static TransactionTemplate tx; static long userId, clubId; static ProbeClock clock;
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString());
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123999999Z");
    static class ProbeClock extends Clock {
        volatile Runnable probe=()->{}; volatile Instant value=NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){probe.run();return value;}
    }
    /** A test-only pause after the production SELECT FOR UPDATE has actually acquired its row. */
    static class ProbeEventRepository extends EventCreationRepository {
        volatile Runnable afterLock=()->{};
        volatile boolean failResponseRead, sawClosedBeforeFailure;
        @Override public java.util.Optional<Event> find(long id,long clubId){
            var event=super.find(id,clubId);
            if(failResponseRead){
                sawClosedBeforeFailure=event.orElseThrow().registrationClosed();
                throw new IllegalStateException("controlled response reread failure");
            }
            return event;
        }
        ProbeEventRepository(JdbcTemplate jdbc){super(jdbc);}
        @Override public java.util.Optional<Event> lock(long id){
            var event=super.lock(id);afterLock.run();return event;
        }
    }
    @Configuration @EnableTransactionManagement static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean ClubRepository clubRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean EventCreationRepository eventRepository(JdbcTemplate jdbc){return new ProbeEventRepository(jdbc);}
        @Bean CurrentUserProvider current(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider current){return new AccessAuthorizer(current);}
        @Bean ProbeClock clock(){return new ProbeClock();}
        @Bean BusinessTime time(ProbeClock clock){return new BusinessTime(clock);}
        @Bean PendingEventEditService editor(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new PendingEventEditService(repo,clubs,access,time);}
        @Bean EventRegistrationClosureService closure(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new EventRegistrationClosureService(repo,clubs,access,time);}
        @Bean JdbcEventRegistrationAccess registrationAccess(JdbcTemplate jdbc){return new JdbcEventRegistrationAccess(jdbc);}
        @Bean cn.edu.club.registration.persistence.JdbcRegistrationRepository registrations(JdbcTemplate jdbc){return new cn.edu.club.registration.persistence.JdbcRegistrationRepository(jdbc);}
        @Bean cn.edu.club.registration.application.RegistrationWriteService registration(EventRegistrationAccess access,BusinessTime time,cn.edu.club.registration.persistence.JdbcRegistrationRepository repo,ClubService clubs){return new cn.edu.club.registration.application.RegistrationWriteService(access,time,repo,clubs);}
        @Bean ObjectMapper mapper(){return new ObjectMapper().findAndRegisterModules();}
        @Bean EventReviewRepository reviews(JdbcTemplate jdbc){return new EventReviewRepository(jdbc);}
        @Bean EventReviewService reviewer(EventCreationRepository repo,EventReviewRepository reviews,ClubService clubs,AccessAuthorizer access,BusinessTime time,ObjectMapper mapper){return new EventReviewService(repo,reviews,clubs,access,time,mapper);}
        @Bean RejectedEventResubmitService resubmitter(EventCreationRepository repo,EventReviewRepository reviews,EventReviewService reviewer,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new RejectedEventResubmitService(repo,reviews,reviewer,clubs,access,time);}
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
        jdbc.update("DELETE FROM registration_request");jdbc.update("DELETE FROM registration_history");jdbc.update("DELETE FROM registration_current");jdbc.update("DELETE FROM registration_queue");jdbc.update("DELETE FROM event_review_history");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");
        clubs=context.getBean(ClubService.class);events=context.getBean(EventCreationService.class);clock=context.getBean(ProbeClock.class);
        editor=context.getBean(PendingEventEditService.class);reviewer=context.getBean(EventReviewService.class);resubmitter=context.getBean(RejectedEventResubmitService.class);
        closure=context.getBean(EventRegistrationClosureService.class);registration=context.getBean(cn.edu.club.registration.application.RegistrationWriteService.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        ((ProbeEventRepository)context.getBean(EventCreationRepository.class)).afterLock=()->{};
        var probe=(ProbeEventRepository)context.getBean(EventCreationRepository.class);probe.failResponseRead=false;probe.sawClosedBeforeFailure=false;
        clock.probe=()->{};clock.value=NOW;jdbc.update("DELETE FROM club_organizer");jdbc.update("DELETE FROM registration_request");jdbc.update("DELETE FROM registration_history");jdbc.update("DELETE FROM registration_current");jdbc.update("DELETE FROM registration_queue");jdbc.update("DELETE FROM event_review_history");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");jdbc.update("DELETE FROM app_user");
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('manager',?,'CLUB_MANAGER')",HASH);
        userId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='manager'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('admin',?,'ADMIN')",HASH);
        adminId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='admin'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('admin2',?,'ADMIN')",HASH);
        secondAdminId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='admin2'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('student',?,'STUDENT')",HASH);
        studentId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='student'",Long.class);
        clubId=clubs.create("Club","").clubId();clubs.assign(userId,clubId);
    }
    static <T>T asManager(Supplier<T> action){
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=new AuthenticatedUser(userId,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    ObjectNode valid(){try{return (ObjectNode)new ObjectMapper().readTree(EventCreationMvcTest.BODY);}catch(Exception e){throw new AssertionError(e);}}
    static <T>T asAdmin(Supplier<T> action){
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=new AuthenticatedUser(Thread.currentThread().getName().startsWith("pool-")?secondAdminId:adminId,"admin","",UserRole.ADMIN,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    com.fasterxml.jackson.databind.JsonNode opinion(String value){return new ObjectMapper().createObjectNode().put("opinion",value);}
    EventReviewService.Detail detail(long id){return asAdmin(()->reviewer.read(id));}
    long count(long id){return jdbc.queryForObject("SELECT COUNT(*) FROM event_review_history WHERE event_id=?",Long.class,id);}
    EventCreationRepository.Event published(){
        var event=asManager(()->events.create(valid()));
        asAdmin(()->reviewer.review(event.eventId(),true,opinion("保留审核意见"),detail(event.eventId()).reviewToken()));
        return context.getBean(EventCreationRepository.class).find(event.eventId(),clubId).orElseThrow();
    }
    EventRegistrationClosureService.Result close(long id,String token){return asManager(()->closure.close(id,new ObjectMapper().createObjectNode(),token));}
    cn.edu.club.registration.application.RegistrationWriteService.Result register(long id){
        return registration.register(new cn.edu.club.registration.application.RegistrationWriteService.Command(studentId,id,
            new cn.edu.club.registration.domain.RegistrationFacts.Request(java.util.UUID.randomUUID().toString(),cn.edu.club.registration.domain.RegistrationFacts.Preconditions.absent())));
    }
    Map<String,Object> row(long id){return jdbc.queryForMap("SELECT * FROM club_event WHERE event_id=?",id);}
    List<Object> registrations(){
        var data=new java.util.ArrayList<Object>();
        for(String table:List.of("registration_current","registration_history","registration_request","registration_queue")){
            var rows=jdbc.queryForList("SELECT * FROM "+table+" ORDER BY 1,2");
            for(var row:rows)row.replaceAll((key,value)->value instanceof byte[] bytes?java.util.HexFormat.of().formatHex(bytes):value);
            data.add(rows);
        }
        return data;
    }
    @Test void firstClosureChangesOnlyFlagAndKeepsRealRegistrationAndReviewHistory(){
        var event=published();register(event.eventId());
        for(int i=0;i<3;i++){
            jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,'STUDENT')","student-extra-"+i,HASH);
            long student=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",Long.class,"student-extra-"+i);
            registration.register(new cn.edu.club.registration.application.RegistrationWriteService.Command(student,event.eventId(),
                new cn.edu.club.registration.domain.RegistrationFacts.Request(java.util.UUID.randomUUID().toString(),cn.edu.club.registration.domain.RegistrationFacts.Preconditions.absent())));
        }
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE event_id=? AND state='WAITLISTED'",Integer.class,event.eventId()));
        var before=row(event.eventId());var retained=registrations();var history=detail(event.eventId()).history();
        var result=close(event.eventId(),PendingEventEditService.editToken(event));
        var after=row(event.eventId());before.put("registration_closed",true);assertEquals(before,after);
        assertTrue(result.event().registrationClosed());assertEquals(retained,registrations());assertEquals(history,detail(event.eventId()).history());
        assertEquals("保留审核意见",asManager(()->reviewer.managerResult(event.eventId())).latestOutcome().opinion());
    }
    @Test void retryAfterDeadlineAndWithStaleSnapshotPerformsZeroUpdates(){
        var event=published();close(event.eventId(),PendingEventEditService.editToken(event));
        clock.value=event.deadline().plusMillis(1);
        jdbc.execute("CREATE TRIGGER forbid_closure_update BEFORE UPDATE ON club_event FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='repeat must not update'");
        try {assertEquals("REGISTRATION_CLOSED",close(event.eventId(),"old").code());assertEquals("REGISTRATION_CLOSED",close(event.eventId(),null).code());}
        finally {jdbc.execute("DROP TRIGGER forbid_closure_update");}
    }
    @Test void exactDeadlineAndNonpublishedIncludingClosedUnknownReject(){
        var event=published();clock.value=event.deadline();
        assertThrows(PendingEventConflict.class,()->close(event.eventId(),PendingEventEditService.editToken(event)));
        clock.value=NOW;
        for(String state:List.of("PENDING_REVIEW","REJECTED","CANCELLED","UNKNOWN"))for(boolean closed:List.of(false,true)){
            jdbc.update("UPDATE club_event SET lifecycle=?,registration_closed=? WHERE event_id=?",state,closed,event.eventId());
            var before=row(event.eventId());assertThrows(PendingEventConflict.class,()->close(event.eventId(),null));assertEquals(before,row(event.eventId()));
        }
    }
    @Test void staleSnapshotCannotCarryContentCapacityOrOwnershipChange(){
        for(String change:List.of("capacity","content","club")){
            var event=published();
            if(change.equals("club"))jdbc.update("UPDATE club_event SET club_id=? WHERE event_id=?",clubs.create("other-club","").clubId(),event.eventId());
            else if(change.equals("content"))jdbc.update("UPDATE club_event SET content='changed content' WHERE event_id=?",event.eventId());
            else jdbc.update("UPDATE club_event SET capacity=capacity+1 WHERE event_id=?",event.eventId());
            var before=row(event.eventId());
            jdbc.execute("CREATE TRIGGER forbid_stale_closure_update BEFORE UPDATE ON club_event FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='stale closure must not update'");
            try {
                if(change.equals("club"))assertThrows(ResourceNotFoundException.class,()->close(event.eventId(),PendingEventEditService.editToken(event))); // HTTP404
                else assertThrows(PendingEventConflict.class,()->close(event.eventId(),PendingEventEditService.editToken(event))); // HTTP409
                assertEquals(before,row(event.eventId()));
            }finally{jdbc.execute("DROP TRIGGER forbid_stale_closure_update");}
        }
    }
    @Test void closeAndRealFirstRegistrationSerializeBothDirections() throws Exception {
        for(boolean closureFirst:List.of(true,false)){
            var event=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.execute(status->{
                    if(closureFirst)close(event.eventId(),PendingEventEditService.editToken(event));else register(event.eventId());
                    long owner=connectionId();
                    pending[0]=submitWaiting(pool,connection,()->closureFirst?register(event.eventId()):close(event.eventId(),PendingEventEditService.editToken(event)));
                    confirmLockWait(closureFirst?"close-before-registration":"registration-before-close",owner,connection,pending[0],"club_event",event.eventId());return null;
                });
                var result=pending[0].get(10,TimeUnit.SECONDS);
                if(closureFirst){var registrationResult=(cn.edu.club.registration.application.RegistrationWriteService.Result)result;assertEquals(cn.edu.club.registration.application.RegistrationWriteService.Outcome.DECISION_ONLY,registrationResult.outcome());}
                assertEquals(closureFirst?0:1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE event_id=?",Integer.class,event.eventId()));
                assertTrue((Boolean)row(event.eventId()).get("registration_closed"));
            }finally{stop(pool);}
        }
    }
    @Test void concurrentClosuresCommitOneUpdateAndOneReadOnlyResult() throws Exception {
        var event=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        jdbc.execute("CREATE TABLE closure_update_probe (updates INT NOT NULL)");jdbc.update("INSERT INTO closure_update_probe VALUES (0)");
        jdbc.execute("CREATE TRIGGER closure_update_probe_trigger AFTER UPDATE ON club_event FOR EACH ROW UPDATE closure_update_probe SET updates=updates+1");
        try {
            tx.execute(status->{close(event.eventId(),PendingEventEditService.editToken(event));long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->close(event.eventId(),PendingEventEditService.editToken(event)));confirmLockWait("close-before-close",owner,connection,pending[0],"club_event",event.eventId());return null;});
            assertEquals("REGISTRATION_CLOSED",((EventRegistrationClosureService.Result)pending[0].get(10,TimeUnit.SECONDS)).code());
            assertTrue((Boolean)row(event.eventId()).get("registration_closed"));
            assertEquals(1,jdbc.queryForObject("SELECT updates FROM closure_update_probe",Integer.class));
        }finally{stop(pool);jdbc.execute("DROP TRIGGER closure_update_probe_trigger");jdbc.execute("DROP TABLE closure_update_probe");}
    }
    @Test void reassignmentDisableAndDeadlineWaitsRecheckUnderLocks() throws Exception {
        for(String change:List.of("membership","disable","deadline")){
            var event=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.execute(status->{
                    String table=change.equals("membership")?"app_user":"club";long key=change.equals("membership")?userId:clubId;
                    jdbc.queryForObject("SELECT "+(table.equals("app_user")?"user_id":"club_id")+" FROM "+table+" WHERE "+(table.equals("app_user")?"user_id":"club_id")+"=? FOR UPDATE",Long.class,key);
                    if(change.equals("membership"))clubs.assign(userId,null);else if(change.equals("disable"))clubs.disable(clubId);
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->close(event.eventId(),PendingEventEditService.editToken(event)));
                    confirmLockWait(change+"-before-close",owner,connection,pending[0],table,key);
                    if(change.equals("deadline"))clock.value=event.deadline();return null;
                });
                var failure=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause();
                if(change.equals("deadline"))assertInstanceOf(PendingEventConflict.class,failure);else assertInstanceOf(ClubFailure.class,failure);
                assertFalse((Boolean)row(event.eventId()).get("registration_closed"));
            }finally{stop(pool);clock.value=NOW;clubs.assign(userId,clubId);jdbc.update("UPDATE club SET status='ACTIVE' WHERE club_id=?",clubId);}
        }
    }
    @Test void cancellationAndUnknownStateCommittedBeforeClosureCannotBypass() throws Exception {
        for(String state:List.of("CANCELLED","UNKNOWN")){
            var event=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.execute(status->{jdbc.update("UPDATE club_event SET lifecycle=?,registration_closed=TRUE WHERE event_id=?",state,event.eventId());long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->close(event.eventId(),PendingEventEditService.editToken(event)));confirmLockWait(state.toLowerCase()+"-before-close",owner,connection,pending[0],"club_event",event.eventId());return null;});
                assertInstanceOf(PendingEventConflict.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());assertEquals(state,row(event.eventId()).get("lifecycle"));
            }finally{stop(pool);}
        }
    }
    @Test void outerTransactionFailureRollsBackClosureAndPreservesRelatedData(){
        var event=published();register(event.eventId());var before=row(event.eventId());var retained=registrations();var history=detail(event.eventId()).history();
        assertThrows(IllegalStateException.class,()->tx.execute(status->{close(event.eventId(),PendingEventEditService.editToken(event));throw new IllegalStateException("controlled rollback");}));
        assertEquals(before,row(event.eventId()));assertEquals(retained,registrations());assertEquals(history,detail(event.eventId()).history());
    }
    @Test void serviceResponseRereadFailureRollsBackItsOwnTransaction(){
        var event=published();register(event.eventId());var before=row(event.eventId());var retained=registrations();var history=detail(event.eventId()).history();
        var probe=(ProbeEventRepository)context.getBean(EventCreationRepository.class);probe.failResponseRead=true;
        assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
        try {
            var failure=assertThrows(IllegalStateException.class,()->close(event.eventId(),PendingEventEditService.editToken(event)));
            assertEquals("controlled response reread failure",failure.getMessage());assertTrue(probe.sawClosedBeforeFailure,"real UPDATE must precede response failure");
        }finally{probe.failResponseRead=false;}
        assertEquals(before,row(event.eventId()));assertEquals(retained,registrations());assertEquals(history,detail(event.eventId()).history());
    }
    @Test void closureFirstBlocksRealDisableAndReassignmentUntilCommit() throws Exception {
        for(String change:List.of("disable","membership")){
            var event=published();var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            jdbc.execute("CREATE TABLE closure_update_probe (updates INT NOT NULL)");jdbc.update("INSERT INTO closure_update_probe VALUES (0)");
            jdbc.execute("CREATE TRIGGER closure_update_probe_trigger AFTER UPDATE ON club_event FOR EACH ROW UPDATE closure_update_probe SET updates=updates+1");
            try {
                tx.execute(status->{
                    assertTrue(close(event.eventId(),PendingEventEditService.editToken(event)).event().registrationClosed());
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->{
                        if(change.equals("disable"))return clubs.disable(clubId);
                        clubs.assign(userId,null);return null;
                    });
                    confirmLockWait("close-before-"+change,owner,connection,pending[0],change.equals("disable")?"club":"app_user",change.equals("disable")?clubId:userId);
                    assertEquals(1,jdbc.queryForObject("SELECT updates FROM closure_update_probe",Integer.class));return null;
                });
                pending[0].get(10,TimeUnit.SECONDS);
                assertTrue((Boolean)row(event.eventId()).get("registration_closed"));assertEquals(1,jdbc.queryForObject("SELECT updates FROM closure_update_probe",Integer.class));
                if(change.equals("disable"))assertEquals("DISABLED",jdbc.queryForObject("SELECT status FROM club WHERE club_id=?",String.class,clubId));
                else assertTrue(clubs.findMembership(userId).isEmpty());
            }finally{
                stop(pool);jdbc.execute("DROP TRIGGER closure_update_probe_trigger");jdbc.execute("DROP TABLE closure_update_probe");
                jdbc.update("UPDATE club SET status='ACTIVE' WHERE club_id=?",clubId);clubs.assign(userId,clubId);
            }
        }
    }
    @Test void dataSourceGuardRejectsNoTransactionReadOnlyAndWrongIsolation(){
        var repo=context.getBean(EventCreationRepository.class);
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,repo::requireClosureTransaction);
        var readOnly=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));readOnly.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);readOnly.setReadOnly(true);
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->readOnly.execute(status->{repo.requireClosureTransaction();return null;}));
        var wrong=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));wrong.setIsolationLevel(java.sql.Connection.TRANSACTION_REPEATABLE_READ);
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->wrong.execute(status->{repo.requireClosureTransaction();return null;}));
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
                    System.out.println("EVENT_REGISTRATION_CLOSURE_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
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
