package cn.edu.club.registration;

import cn.edu.club.event.*;
import cn.edu.club.time.BusinessTime;
import cn.edu.club.registration.application.RegistrationWriteService;
import cn.edu.club.registration.application.RegistrationWriteService.*;
import cn.edu.club.registration.domain.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import cn.edu.club.club.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

/** 真 V1→V5、B 活动锁和 Spring 事务；不启动 HTTP 或真实身份认证。 */
@EnabledIfEnvironmentVariable(named="REGISTRATION_WRITE_MYSQL_TEST", matches="true")
class RegistrationWriteMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc,observer;
    static RegistrationWriteService service;
    static FaultRepository repository;
    static final Instant NOW=Instant.parse("2026-11-09T01:00:00.123Z");
    static final java.util.concurrent.atomic.AtomicReference<Instant> clock=new java.util.concurrent.atomic.AtomicReference<>(NOW);
    static final ThreadLocal<Long> lockConnection=new ThreadLocal<>();
    static final Queue<Long> entrants=new ConcurrentLinkedQueue<>();
    static volatile boolean capture;
    static volatile String faultStage="";
    @Configuration @EnableTransactionManagement(proxyTargetClass=true)
    static class Config {
        @Bean DriverManagerDataSource dataSource() {
            String url=System.getenv("REGISTRATION_WRITE_TEST_URL");
            if(url==null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_registration_write_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("只允许全新隔离库");
            return new DriverManagerDataSource(url,System.getenv("REGISTRATION_WRITE_TEST_USER"),System.getenv("REGISTRATION_WRITE_TEST_PASSWORD"));
        }
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager transactionManager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean JdbcEventRegistrationAccess realEventAccess(JdbcTemplate jdbc){return new JdbcEventRegistrationAccess(jdbc);}
        @Bean @Primary EventRegistrationAccess tracedAccess(JdbcEventRegistrationAccess real,JdbcTemplate jdbc){
            return id -> {
                long connection=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);
                if(capture)entrants.add(connection);
                LockedEvent result=real.lockForRegistration(id);
                assertEquals(connection,jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class));
                lockConnection.set(connection);return result;
            };
        }
        @Bean BusinessTime time(){return new BusinessTime(new Clock(){
            @Override public ZoneId getZone(){return ZoneOffset.UTC;}
            @Override public Clock withZone(ZoneId zone){return Clock.fixed(instant(),zone);}
            @Override public Instant instant(){return clock.get();}
        });}
        @Bean FaultRepository repository(JdbcTemplate jdbc){return new FaultRepository(jdbc);}
        @Bean ClubRepository clubsRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean RegistrationWriteService service(EventRegistrationAccess events,BusinessTime time,FaultRepository repository,ClubService clubs){
            return new RegistrationWriteService(events,time,repository,clubs);
        }
    }
    static class InjectedFailure extends RuntimeException {}
    static class FaultRepository extends JdbcRegistrationRepository {
        FaultRepository(JdbcTemplate jdbc){super(jdbc);}
        void checkpoint(String stage){
            assertEquals(lockConnection.get(),jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class));
            assertEquals("READ-COMMITTED",jdbc.queryForObject("SELECT @@transaction_isolation",String.class));
            if(faultStage.equals(stage))throw new InjectedFailure();
        }
        @Override public long nextWaitSequence(long event){long n=super.nextWaitSequence(event);checkpoint("queue");return n;}
        @Override public CurrentRegistration insertFirst(long user,long event,ParticipationState state,Instant now,Long seq){var c=super.insertFirst(user,event,state,now,seq);checkpoint("current");return c;}
        @Override public void appendCreationHistory(CurrentRegistration c,long user){super.appendCreationHistory(c,user);checkpoint("history");}
        @Override public void saveFirstIntent(CurrentRegistration c,long user,long event,Request request){super.saveFirstIntent(c,user,event,request);checkpoint("request");}
    }
    @BeforeAll static void connect(){
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()",Integer.class));
        var ds=context.getBean(DriverManagerDataSource.class);
        Flyway f=Flyway.configure().dataSource(ds).target("5").load();assertEquals(5,f.migrate().migrationsExecuted);f.validate();
        service=context.getBean(RegistrationWriteService.class);repository=context.getBean(FaultRepository.class);
        String schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        observer=new JdbcTemplate(new DriverManagerDataSource(ds.getUrl().replace("/"+schema+"?","/performance_schema?"),
            System.getenv("REGISTRATION_WRITE_OBSERVER_USER"),System.getenv("REGISTRATION_WRITE_OBSERVER_PASSWORD")));
        observer.setQueryTimeout(2);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void seed(){
        faultStage="";clock.set(NOW.plusNanos(999999));capture=false;entrants.clear();lockConnection.remove();
        for(String table:List.of("registration_request","registration_history","registration_current","registration_queue","club_event","club_organizer","club","app_user"))jdbc.update("DELETE FROM "+table);
        String hash=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(UUID.randomUUID().toString());
        for(int i=1;i<=3;i++)jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,'STUDENT')",i,"test"+i,hash);
        jdbc.update("INSERT INTO club(club_id,name) VALUES (7,'真实启用社团'),(8,'其他停用社团')");
        jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=8");
        jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity) VALUES (1,7,'PUBLISHED','2026-11-10 00:00:00.000',1)");
    }
    static Command command(long user,String id){return new Command(user,1,new Request(id,Preconditions.absent()));}
    static List<Map<String,Object>> snapshot(){
        List<Map<String,Object>> all=new ArrayList<>();
        for(String table:List.of("registration_current","registration_history","registration_request","registration_queue")){
            for(var row:jdbc.queryForList("SELECT * FROM "+table+" ORDER BY 1,2")){
                Map<String,Object> copy=new LinkedHashMap<>();copy.put("table",table);
                row.forEach((k,v)->copy.put(k,v instanceof byte[] bytes?HexFormat.of().formatHex(bytes):v));all.add(copy);
            }
        }return all;
    }
    static int count(String table){return jdbc.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class);}
    static void assertFirstFields(CurrentRegistration c,long user,String id){
        var timestamp=LocalDateTime.ofInstant(NOW,ZoneOffset.UTC);
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE registration_id=? AND event_id=1 AND user_id=? AND round_no=1 AND version_no=1 AND state=? AND registered_at=? AND wait_seq <=> ?",Integer.class,c.id(),user,c.state().name(),timestamp,c.waitOrder()));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE registration_id=? AND round_no=1 AND version_after=1 AND action='REGISTER' AND from_state IS NULL AND to_state=? AND occurred_at=? AND operator_user_id=? AND wait_seq <=> ? AND reason IS NULL",Integer.class,c.id(),c.state().name(),timestamp,user,c.waitOrder()));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE user_id=? AND event_id=1 AND action='REGISTER' AND request_id=? AND intent_type='FIRST' AND expected_state='ABSENT' AND expected_round IS NULL AND expected_version IS NULL AND registration_id=? AND success_round=1 AND created_at=?",Integer.class,user,JdbcRegistrationRepository.requestBytes(id),c.id(),timestamp));
    }
    @Test void firstEffectiveWritesThreeTablesInOneConnection(){
        var r=service.register(command(1,"first"));assertEquals(Outcome.CREATED,r.outcome());
        var c=r.current().orElseThrow();assertEquals(ParticipationState.EFFECTIVE,c.state());assertEquals(1,c.round());assertEquals(1,c.version());assertEquals(NOW,c.registeredAt());assertNull(c.waitOrder());
        assertEquals(1,count("registration_current"));assertEquals(1,count("registration_history"));assertEquals(1,count("registration_request"));assertEquals(0,count("registration_queue"));
        assertFirstFields(c,1,"first");System.out.println("WRITE_EFFECTIVE="+snapshot());
    }
    @Test void fullCapacityCreatesMonotonicWaitlist(){
        service.register(command(1,"effective"));var r=service.register(command(2,"wait1"));var s=service.register(command(3,"wait2"));
        assertEquals(ParticipationState.WAITLISTED,r.current().orElseThrow().state());assertEquals(1L,r.current().orElseThrow().waitOrder());assertEquals(2L,s.current().orElseThrow().waitOrder());
        assertEquals(2L,jdbc.queryForObject("SELECT last_seq FROM registration_queue",Long.class));
        assertEquals(3,count("registration_history"));assertEquals(3,count("registration_request"));assertFirstFields(r.current().orElseThrow(),2,"wait1");assertFirstFields(s.current().orElseThrow(),3,"wait2");System.out.println("WRITE_WAITLIST="+snapshot());
    }
    @ParameterizedTest @CsvSource({"false,false","false,true","true,false","true,true"})
    void sameAndDifferentRequestDuplicatesAreReadOnly(boolean waiting,boolean different){
        if(waiting)service.register(command(1,"occupier"));
        var original=service.register(command(2,"original"));
        jdbc.update("UPDATE registration_current SET version_no=2 WHERE user_id=2");
        jdbc.update("UPDATE club_event SET registration_closed=true,deadline='2026-01-01' WHERE event_id=1");
        var before=snapshot();var r=service.register(command(2,different?"other":"original"));
        assertEquals(RegistrationDecision.Kind.EXISTING,r.decision().orElseThrow().kind());assertEquals(2,r.current().orElseThrow().version());
        assertEquals(original.current().orElseThrow().waitOrder(),r.current().orElseThrow().waitOrder());assertEquals(before,snapshot());
    }
    @ParameterizedTest @ValueSource(strings={"queue","current","history","request"})
    void failuresRollbackAllFourTables(String stage){
        service.register(command(1,"occupier"));var before=snapshot();faultStage=stage;
        assertThrows(InjectedFailure.class,()->service.register(command(2,"fail-"+stage)));
        assertEquals(before,snapshot());System.out.println("ROLLBACK_STAGE="+stage+"; committedSnapshot="+snapshot());
        faultStage="";assertEquals(1L,service.register(command(2,"recover-"+stage)).current().orElseThrow().waitOrder());
    }
    @Test void existingNonzeroCursorRollsBackAndNextSuccessUsesNextSequence(){
        service.register(command(1,"cursor-occupier"));
        var firstWaiter=service.register(command(2,"cursor-first-waiter"));
        assertEquals(1L,firstWaiter.current().orElseThrow().waitOrder());
        assertEquals(1L,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class));
        var before=snapshot();faultStage="request";
        // 在四表均已变更后失败，覆盖已有游标的UPDATE回滚，而非仅新游标INSERT回滚。
        assertThrows(InjectedFailure.class,()->service.register(command(3,"cursor-failed")));
        assertEquals(before,snapshot());
        assertEquals(1L,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class));
        faultStage="";
        var recovered=service.register(command(3,"cursor-recovered"));
        assertEquals(Outcome.CREATED,recovered.outcome());
        assertEquals(ParticipationState.WAITLISTED,recovered.current().orElseThrow().state());
        assertEquals(2L,recovered.current().orElseThrow().waitOrder());
        assertEquals(2L,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class));
        assertEquals(3,count("registration_current"));assertEquals(3,count("registration_history"));assertEquals(3,count("registration_request"));assertEquals(1,count("registration_queue"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE request_id=?",Integer.class,JdbcRegistrationRepository.requestBytes("cursor-failed")));
        System.out.println("EXISTING_CURSOR_ROLLBACK previous=1 recoveredNext=2 committedSnapshot="+snapshot());
    }
    @ParameterizedTest @ValueSource(strings={"current","history","request"})
    void effectiveFailuresRollbackAllWrittenTables(String stage){
        var before=snapshot();faultStage=stage;
        assertThrows(InjectedFailure.class,()->service.register(command(1,"effective-fail-"+stage)));
        assertEquals(before,snapshot());System.out.println("EFFECTIVE_ROLLBACK_STAGE="+stage+"; committedSnapshot="+snapshot());
    }
    @ParameterizedTest @ValueSource(strings={"closed","equal","after"})
    void closedAndDeadlineNeverWrite(String restriction){
        if(restriction.equals("closed"))jdbc.update("UPDATE club_event SET registration_closed=true");
        else jdbc.update("UPDATE club_event SET deadline=?",LocalDateTime.ofInstant(restriction.equals("equal")?NOW:NOW.minusMillis(1),ZoneOffset.UTC));
        var before=snapshot();assertEquals(RegistrationDecision.Kind.REJECTED,service.register(command(1,"reject")).decision().orElseThrow().kind());assertEquals(before,snapshot());
    }
    @ParameterizedTest @ValueSource(strings={"PENDING_REVIEW","REJECTED","UNKNOWN","published","DRAFT"})
    void unsupportedLifecycleNeverWrites(String lifecycle){
        jdbc.update("UPDATE club_event SET lifecycle=?",lifecycle);
        assertThrows(EventRegistrationStateException.class,()->service.register(command(1,"unsupported")));assertTrue(snapshot().isEmpty());
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void disabledClubNeverWrites(boolean full){
        if(full)service.register(command(1,"occupier"));
        context.getBean(ClubService.class).disable(7);
        var before=snapshot();
        var failure=assertThrows(ClubFailure.class,()->service.register(command(2,"disabled")));
        assertEquals("CLUB_DISABLED",failure.code());assertEquals(409,failure.status());
        assertEquals(before,snapshot());
        System.out.println("DISABLED_CLUB full="+full+" code="+failure.code()+" unchanged="+snapshot());
    }
    @ParameterizedTest @CsvSource({"false,false","false,true","true,false","true,true"})
    void disabledClubLegalSameRoundRepeatIsReadOnly(boolean waiting,boolean different){
        if(waiting)service.register(command(1,"occupier"));
        var original=service.register(command(2,"original"));
        context.getBean(ClubService.class).disable(7);var before=snapshot();
        var repeated=service.register(command(2,different?"another":"original"));
        assertEquals(Outcome.DECISION_ONLY,repeated.outcome());
        assertEquals(RegistrationDecision.Kind.EXISTING,repeated.decision().orElseThrow().kind());
        assertEquals(original.current(),repeated.current());assertEquals(before,snapshot());
        System.out.println("DISABLED_CLUB_REPEAT waiting="+waiting+" differentRequest="+different+" result="+repeated+" unchanged="+snapshot());
    }
    static TransactionTemplate transaction(){
        var tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);return tx;
    }
    @Test void missingClubFailsAtRealServiceAndForeignKeyRejectsDanglingActivity(){
        assertEquals(1,jdbc.queryForObject("SELECT @@foreign_key_checks",Integer.class));
        var before=snapshot();
        var failure=assertThrows(ClubFailure.class,()->transaction().execute(s->{context.getBean(ClubService.class).requireActiveClub(999);return null;}));
        assertEquals("RESOURCE_NOT_FOUND",failure.code());assertEquals(404,failure.status());
        assertThrows(DataIntegrityViolationException.class,()->jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity) VALUES (2,999,'PUBLISHED','2026-11-10',1)"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event WHERE event_id=2",Integer.class));
        assertEquals(before,snapshot());
        System.out.println("MISSING_CLUB realService="+failure.code()+" foreignKeyChecks=1 danglingActivityRejected=true unchanged="+snapshot());
    }
    @Test void realClubServiceRequiresOwningTransaction(){
        assertThrows(IllegalTransactionStateException.class,()->context.getBean(ClubService.class).requireActiveClub(7));
    }
    @Test void cancelledActivityReturnsCurrentInvalidationWithoutWrites(){
        service.register(command(1,"original"));jdbc.update("UPDATE club_event SET lifecycle='CANCELLED'");var before=snapshot();
        var r=service.register(command(1,"original"));assertEquals(RegistrationDecision.Kind.EVENT_CANCELLED,r.decision().orElseThrow().kind());assertEquals(ParticipationState.EVENT_INVALIDATED,r.current().orElseThrow().state());assertEquals(before,snapshot());
    }
    @Test void firstRequestForCancelledActivityNeverWrites(){
        jdbc.update("UPDATE club_event SET lifecycle='CANCELLED'");var before=snapshot();
        assertEquals(RegistrationDecision.Kind.EVENT_CANCELLED,service.register(command(1,"cancelled-first")).decision().orElseThrow().kind());assertEquals(before,snapshot());
    }
    @Test void sameRequestWithChangedConditionsIsReadOnlyRejected(){
        service.register(command(1,"same"));var before=snapshot();
        var r=service.register(new Command(1,1,new Request("same",Preconditions.cancelled(1,1))));
        assertEquals(RegistrationDecision.Kind.REJECTED,r.decision().orElseThrow().kind());assertEquals(Set.of(RegistrationDecision.Reason.REQUEST_MISMATCH),r.decision().orElseThrow().reasons());assertEquals(before,snapshot());
    }
    @Test void requestBytesAreMatchedExactlyThroughRepository(){
        service.register(command(1,"Exact "));
        var tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.execute(status->{assertTrue(repository.request(1,1,"Exact ").isPresent());assertTrue(repository.request(1,1,"Exact").isEmpty());assertTrue(repository.request(1,1,"exact ").isEmpty());return null;});
    }
    @Test void multibyteBoundaryAndInvalidRequestIds(){
        String boundary="中".repeat(42)+"ab";assertEquals(128,boundary.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
        assertEquals(Outcome.CREATED,service.register(command(1,boundary)).outcome());var before=snapshot();
        for(String invalid:List.of(boundary+"x","中".repeat(43),String.valueOf((char)0xD800)," "))
            assertThrows(IllegalArgumentException.class,()->service.register(command(2,invalid)));
        assertEquals(before,snapshot());
    }
    @Test void reapplicationNowUsesExistingInternalTransaction(){
        service.register(command(1,"old"));jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=2");var before=snapshot();
        var r=service.register(new Command(1,1,new Request("new",Preconditions.cancelled(1,2))));assertEquals(Outcome.CREATED,r.outcome());assertEquals(2,r.current().orElseThrow().round());assertEquals(3,r.current().orElseThrow().version());assertEquals(1,count("registration_current"));assertEquals(2,count("registration_request"));
    }
    @Test void repositoryRequiresTransaction(){assertThrows(IllegalTransactionStateException.class,()->repository.current(1,1));}
    @Test void lastPlaceCompetitionUsesRealActivityLock()throws Exception{compete(false);}
    @Test void simultaneousDuplicateCreatesOnlyOnce()throws Exception{compete(true);}
    @Test void lockWaitCrossesDeadlineAndDoesNotWrite()throws Exception{compete(false,true);}
    @ParameterizedTest @ValueSource(booleans={false,true})
    void sameStudentSameRequestConcurrentRetryCreatesOnlyOnce(boolean waiting)throws Exception{
        if(waiting)assertEquals(Outcome.CREATED,service.register(command(3,"occupier")).outcome());
        compete(true,false,true,waiting);
    }
    void awaitClubLock(long waiter,long owner,String requestedMode,String heldMode)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);List<Map<String,Object>> rows=List.of();
        while(System.nanoTime()<end){
            rows=observer.queryForList("""
                SELECT t.PROCESSLIST_ID waiter,b.PROCESSLIST_ID owner,l.OBJECT_NAME table_name,
                       l.INDEX_NAME index_name,l.LOCK_DATA lock_key,l.LOCK_MODE requested_mode,h.LOCK_MODE held_mode
                FROM performance_schema.data_lock_waits w
                JOIN performance_schema.threads t ON t.THREAD_ID=w.REQUESTING_THREAD_ID
                JOIN performance_schema.threads b ON b.THREAD_ID=w.BLOCKING_THREAD_ID
                JOIN performance_schema.data_locks l ON l.ENGINE=w.ENGINE AND l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID
                JOIN performance_schema.data_locks h ON h.ENGINE=w.ENGINE AND h.ENGINE_LOCK_ID=w.BLOCKING_ENGINE_LOCK_ID
                WHERE t.PROCESSLIST_ID=? AND b.PROCESSLIST_ID=? AND l.OBJECT_SCHEMA=?
                  AND l.OBJECT_NAME='club' AND l.INDEX_NAME='PRIMARY' AND l.LOCK_DATA='7'
                  AND l.LOCK_TYPE='RECORD' AND l.LOCK_STATUS='WAITING' AND l.LOCK_MODE LIKE ?
                  AND h.OBJECT_SCHEMA=l.OBJECT_SCHEMA AND h.OBJECT_NAME=l.OBJECT_NAME
                  AND h.INDEX_NAME='PRIMARY' AND h.LOCK_DATA=l.LOCK_DATA
                  AND h.LOCK_STATUS='GRANTED' AND h.LOCK_MODE LIKE ?
                """,waiter,owner,jdbc.queryForObject("SELECT DATABASE()",String.class),requestedMode+"%",heldMode+"%");
            if(!rows.isEmpty())break;Thread.sleep(20);
        }
        assertFalse(rows.isEmpty(),"必须观测社团主键7真实行锁的等待/持有连接及模式");
        System.out.println("CLUB_INTEGRATION_LOCK_WAIT="+rows);
    }
    void assertActivityLockHeld(long connection){
        assertTrue(observer.queryForObject("""
            SELECT COUNT(*) FROM performance_schema.data_locks l
            JOIN performance_schema.threads t ON t.THREAD_ID=l.THREAD_ID
            WHERE t.PROCESSLIST_ID=? AND l.OBJECT_SCHEMA=? AND l.OBJECT_NAME='club_event'
              AND l.INDEX_NAME='PRIMARY' AND l.LOCK_DATA='1' AND l.LOCK_STATUS='GRANTED'
              AND l.LOCK_MODE LIKE 'X%'
            """,Integer.class,connection,jdbc.queryForObject("SELECT DATABASE()",String.class))>0);
    }
    static void recordCommit(Queue<String> order,String label){
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization(){
                @Override public void afterCommit(){order.add(label);}
            });
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void disableCommitsFirstRegistrationWaitsThenRejectsWithoutWrites(boolean full)throws Exception{
        if(full)service.register(command(3,"occupier"));
        var before=snapshot();
        var clubs=context.getBean(ClubService.class);var manager=context.getBean(PlatformTransactionManager.class);
        var definition=new org.springframework.transaction.support.DefaultTransactionDefinition();definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var owner=manager.getTransaction(definition);var pool=Executors.newSingleThreadExecutor();var order=new ConcurrentLinkedQueue<String>();
        try{
            clubs.disable(7);recordCommit(order,"disable");
            long ownerId=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);capture=true;
            var future=pool.submit(()->assertThrows(ClubFailure.class,()->transaction().execute(s->{recordCommit(order,"register");return service.register(command(1,"after-disable"));})));
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            while(entrants.isEmpty() && System.nanoTime()<end)Thread.sleep(20);
            assertEquals(1,entrants.size());long waiter=entrants.iterator().next();
            awaitClubLock(waiter,ownerId,"S","X");assertActivityLockHeld(waiter);assertFalse(future.isDone());
            manager.commit(owner);
            var failure=future.get(10,TimeUnit.SECONDS);assertEquals("CLUB_DISABLED",failure.code());
            assertEquals(List.of("disable"),new ArrayList<>(order));assertEquals(before,snapshot());
            System.out.println("CLUB_DISABLE_FIRST full="+full+" commitOrder="+order+" registrationRolledBack="+failure.code()+" committedSnapshot="+snapshot());
        }finally{capture=false;if(!owner.isCompleted())manager.rollback(owner);pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void clubLockWaitCrossesDeadlineAndDoesNotWrite(boolean full)throws Exception{
        if(full)service.register(command(3,"occupier"));
        var before=snapshot();
        Instant deadline=NOW.plusMillis(1);
        jdbc.update("UPDATE club_event SET deadline=?",LocalDateTime.ofInstant(deadline,ZoneOffset.UTC));
        var manager=context.getBean(PlatformTransactionManager.class);
        var definition=new org.springframework.transaction.support.DefaultTransactionDefinition();definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var owner=manager.getTransaction(definition);var pool=Executors.newSingleThreadExecutor();
        try{
            context.getBean(ClubService.class).update(7,"真实启用社团","持有真实社团更新锁");
            long ownerId=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);capture=true;
            var future=pool.submit(()->service.register(command(1,"club-wait-deadline")));
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            while(entrants.isEmpty() && System.nanoTime()<end)Thread.sleep(20);
            assertEquals(1,entrants.size());long waiter=entrants.iterator().next();
            awaitClubLock(waiter,ownerId,"S","X");assertActivityLockHeld(waiter);assertFalse(future.isDone());
            clock.set(deadline.plusNanos(999999));manager.commit(owner);
            var result=future.get(10,TimeUnit.SECONDS);
            assertEquals(Outcome.DECISION_ONLY,result.outcome());assertEquals(RegistrationDecision.Kind.REJECTED,result.decision().orElseThrow().kind());
            assertEquals(Set.of(RegistrationDecision.Reason.DEADLINE_REACHED),result.decision().orElseThrow().reasons());
            assertEquals(before,snapshot());
            System.out.println("CLUB_LOCK_CROSSES_DEADLINE full="+full+" result="+result+" committedSnapshot="+snapshot());
        }finally{capture=false;if(!owner.isCompleted())manager.rollback(owner);pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void registrationCommitsFirstDisableWaitsAndPreservesRegistration(boolean full)throws Exception{
        if(full)service.register(command(3,"occupier"));
        var clubs=context.getBean(ClubService.class);var manager=context.getBean(PlatformTransactionManager.class);
        var definition=new org.springframework.transaction.support.DefaultTransactionDefinition();definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var owner=manager.getTransaction(definition);var pool=Executors.newSingleThreadExecutor();var order=new ConcurrentLinkedQueue<String>();
        var connections=new ArrayBlockingQueue<Long>(1);
        try{
            var created=service.register(command(1,"before-disable"));assertEquals(Outcome.CREATED,created.outcome());recordCommit(order,"register");
            long ownerId=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);assertActivityLockHeld(ownerId);
            var future=pool.submit(()->transaction().execute(s->{connections.add(jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class));recordCommit(order,"disable");return clubs.disable(7);}));
            Long waiter=connections.poll(5,TimeUnit.SECONDS);assertNotNull(waiter);
            awaitClubLock(waiter,ownerId,"X","S");assertFalse(future.isDone());assertTrue(order.isEmpty());
            manager.commit(owner);
            assertEquals("DISABLED",future.get(10,TimeUnit.SECONDS).status());
            assertEquals(List.of("register","disable"),new ArrayList<>(order));
            assertFirstFields(created.current().orElseThrow(),1,"before-disable");
            assertEquals(full?ParticipationState.WAITLISTED:ParticipationState.EFFECTIVE,created.current().orElseThrow().state());
            for(String table:List.of("registration_current","registration_history","registration_request"))assertEquals(full?2:1,count(table));
            assertEquals(full?1:0,count("registration_queue"));
            if(full)assertEquals(1L,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class));
            var before=snapshot();var repeat=service.register(command(1,"before-disable"));
            assertEquals(Outcome.DECISION_ONLY,repeat.outcome());assertEquals(RegistrationDecision.Kind.EXISTING,repeat.decision().orElseThrow().kind());
            assertEquals(created.current(),repeat.current());assertEquals(before,snapshot());
            System.out.println("CLUB_REGISTER_FIRST full="+full+" commitOrder="+order+" repeat="+repeat+" committedSnapshot="+snapshot());
        }finally{if(!owner.isCompleted())manager.rollback(owner);pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
    }
    @Test void clubLockTimeoutRollsBackWithoutAdvancingExistingQueue()throws Exception{
        service.register(command(1,"occupier"));service.register(command(2,"existing-waiter"));
        var before=snapshot();
        var manager=context.getBean(PlatformTransactionManager.class);
        var definition=new org.springframework.transaction.support.DefaultTransactionDefinition();definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var owner=manager.getTransaction(definition);var pool=Executors.newSingleThreadExecutor();
        try{
            context.getBean(ClubService.class).update(7,"真实启用社团","超时测试持锁");
            long ownerId=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);capture=true;
            var future=pool.submit(()->assertThrows(org.springframework.dao.CannotAcquireLockException.class,()->transaction().execute(s->{
                jdbc.execute("SET SESSION innodb_lock_wait_timeout=2");
                return service.register(command(3,"club-timeout"));
            })));
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            while(entrants.isEmpty() && System.nanoTime()<end)Thread.sleep(20);
            assertEquals(1,entrants.size());long waiter=entrants.iterator().next();
            awaitClubLock(waiter,ownerId,"S","X");assertActivityLockHeld(waiter);
            var failure=future.get(10,TimeUnit.SECONDS);
            var sql=(java.sql.SQLException)failure.getMostSpecificCause();assertEquals(1205,sql.getErrorCode());
            manager.rollback(owner);
            assertEquals(before,snapshot());assertEquals(1L,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class));
            var recovery=service.register(command(3,"after-timeout"));assertEquals(Outcome.CREATED,recovery.outcome());assertEquals(2L,recovery.current().orElseThrow().waitOrder());
            assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE request_id=?",Integer.class,JdbcRegistrationRepository.requestBytes("club-timeout")));
            System.out.println("CLUB_LOCK_TIMEOUT mysqlError="+sql.getErrorCode()+" beforeUnchanged=true recovery="+recovery+" committedSnapshot="+snapshot());
        }finally{capture=false;if(!owner.isCompleted())manager.rollback(owner);pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
    }
    void compete(boolean sameUser)throws Exception{compete(sameUser,false);}
    void compete(boolean sameUser,boolean crossesDeadline)throws Exception{
        compete(sameUser,crossesDeadline,false,false);
    }
    void compete(boolean sameUser,boolean crossesDeadline,boolean sameRequest,boolean waitingSeat)throws Exception{
        Instant deadline=NOW.plusMillis(1);
        if(crossesDeadline)jdbc.update("UPDATE club_event SET deadline=?",LocalDateTime.ofInstant(deadline,ZoneOffset.UTC));
        var manager=context.getBean(PlatformTransactionManager.class);var definition=new org.springframework.transaction.support.DefaultTransactionDefinition();definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var owner=manager.getTransaction(definition);var pool=Executors.newFixedThreadPool(2);List<Future<Result>> futures=new ArrayList<>();
        try{
            context.getBean(EventRegistrationAccess.class).lockForRegistration(1L);long ownerId=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);
            capture=true;var gate=new CountDownLatch(1);
            for(int i=1;i<=2;i++){final int n=i;futures.add(pool.submit(()->{assertTrue(gate.await(5,TimeUnit.SECONDS));return service.register(command(sameUser?1:n,sameRequest?"same-request":"concurrent-"+n));}));}
            gate.countDown();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);boolean waiting=false;
            while(System.nanoTime()<end){
                if(entrants.size()==2){
                    waiting=true;
                    for(long waiter:entrants){
                        int records=observer.queryForObject("""
                            SELECT COUNT(*) FROM performance_schema.data_lock_waits w
                            JOIN performance_schema.threads t ON t.THREAD_ID=w.REQUESTING_THREAD_ID
                            JOIN performance_schema.threads b ON b.THREAD_ID=w.BLOCKING_THREAD_ID
                            JOIN performance_schema.data_locks l ON l.ENGINE=w.ENGINE AND l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID
                            JOIN performance_schema.data_locks h ON h.ENGINE=w.ENGINE AND h.ENGINE_LOCK_ID=w.BLOCKING_ENGINE_LOCK_ID
                            WHERE t.PROCESSLIST_ID=? AND b.PROCESSLIST_ID=? AND l.OBJECT_SCHEMA=?
                            AND l.OBJECT_NAME='club_event' AND l.INDEX_NAME='PRIMARY' AND l.LOCK_DATA='1' AND l.LOCK_TYPE='RECORD' AND l.LOCK_STATUS='WAITING'
                            AND h.OBJECT_SCHEMA=l.OBJECT_SCHEMA AND h.OBJECT_NAME=l.OBJECT_NAME AND h.INDEX_NAME='PRIMARY' AND h.LOCK_DATA='1' AND h.LOCK_STATUS='GRANTED'
                            """,Integer.class,waiter,ownerId,jdbc.queryForObject("SELECT DATABASE()",String.class));
                        waiting &= records>0;
                    }if(waiting)break;
                }Thread.sleep(20);
            }
            assertTrue(waiting,"必须确认两条真实连接在目标活动上等待，才释放锁");for(var f:futures)assertFalse(f.isDone());
            System.out.println("WRITE_LOCK_WAIT owner="+ownerId+" waiters="+entrants+" event=1 confirmedBeforeRelease=true");
            if(crossesDeadline)clock.set(deadline.plusNanos(999999));
            manager.commit(owner);List<Result> results=new ArrayList<>();for(var f:futures)results.add(f.get(10,TimeUnit.SECONDS));
            if(crossesDeadline){
                for(var r:results){assertEquals(RegistrationDecision.Kind.REJECTED,r.decision().orElseThrow().kind());assertEquals(Set.of(RegistrationDecision.Reason.DEADLINE_REACHED),r.decision().orElseThrow().reasons());}
                assertTrue(snapshot().isEmpty());System.out.println("WRITE_LOCK_CROSSES_DEADLINE results="+results+" committedSnapshot="+snapshot());return;
            }
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='EFFECTIVE'",Integer.class));
            int total=sameUser?(waitingSeat?2:1):2;
            assertEquals(total,count("registration_current"));assertEquals(total,count("registration_history"));assertEquals(total,count("registration_request"));
            for(int index=0;index<results.size();index++){
                long userId=sameUser?1:index+1;
                var returned=results.get(index).current().orElseThrow();
                var stored=jdbc.queryForMap("SELECT registration_id,state,wait_seq FROM registration_current WHERE event_id=1 AND user_id=?",userId);
                assertEquals(((Number)stored.get("registration_id")).longValue(),returned.id(),"返回报名ID必须属于对应学生");
                assertEquals(stored.get("state"),returned.state().name(),"返回状态必须匹配该学生已提交的记录");
                assertEquals(stored.get("wait_seq"),returned.waitOrder());
                assertTrue(results.get(index).decision().orElseThrow().reasons().isEmpty());
            }
            if(sameUser){
                assertEquals(1,results.stream().filter(r->r.outcome()==Outcome.CREATED).count());
                assertEquals(1,results.stream().filter(r->r.outcome()==Outcome.DECISION_ONLY && r.decision().orElseThrow().kind()==RegistrationDecision.Kind.EXISTING).count());
                var created=results.stream().filter(r->r.outcome()==Outcome.CREATED).findFirst().orElseThrow();
                assertEquals(waitingSeat?RegistrationDecision.Kind.CREATE_WAITLISTED:RegistrationDecision.Kind.CREATE_EFFECTIVE,created.decision().orElseThrow().kind());
                assertEquals(results.get(0).current(),results.get(1).current(),"创建和重复响应必须返回同一完整报名记录");
                assertEquals(waitingSeat?1:0,count("registration_queue"));
                if(sameRequest){
                    assertFirstFields(created.current().orElseThrow(),1,"same-request");
                    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE user_id=1 AND request_id=?",Integer.class,JdbcRegistrationRepository.requestBytes("same-request")));
                    assertEquals(waitingSeat?Long.valueOf(1):null,created.current().orElseThrow().waitOrder());
                    if(waitingSeat)assertEquals(1L,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class));
                }
            }else {
                for(var r:results){
                    assertEquals(Outcome.CREATED,r.outcome());
                    assertEquals(r.current().orElseThrow().state()==ParticipationState.EFFECTIVE?RegistrationDecision.Kind.CREATE_EFFECTIVE:RegistrationDecision.Kind.CREATE_WAITLISTED,r.decision().orElseThrow().kind());
                }
                assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='WAITLISTED'",Integer.class));assertEquals(1L,jdbc.queryForObject("SELECT last_seq FROM registration_queue",Long.class));
            }
            System.out.println("WRITE_CONCURRENT sameUser="+sameUser+" sameRequest="+sameRequest+" waitingSeat="+waitingSeat+" inputs="+(sameUser?"1,1":"1,2")+" results="+results+" committedSnapshot="+snapshot());
        }finally{capture=false;if(!owner.isCompleted())manager.rollback(owner);pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));lockConnection.remove();}
    }
}
