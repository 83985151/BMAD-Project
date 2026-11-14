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

/** 真 V1→V9、B 活动锁和 Spring 事务；不启动 HTTP 或真实身份认证。 */
@EnabledIfEnvironmentVariable(named="REGISTRATION_REAPPLY_MYSQL_TEST", matches="true")
class RegistrationReapplyMySqlTest {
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
            String url=System.getenv("REGISTRATION_REAPPLY_TEST_URL");
            if(url==null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_registration_reapply_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("只允许全新隔离库");
            return new DriverManagerDataSource(url,System.getenv("REGISTRATION_REAPPLY_TEST_USER"),System.getenv("REGISTRATION_REAPPLY_TEST_PASSWORD"));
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
        @Override public CurrentRegistration updateForReapply(CurrentRegistration p,long u,long e,ParticipationState st,Instant now,Long seq){var c=super.updateForReapply(p,u,e,st,now,seq);checkpoint("current");return c;}
        @Override public void appendReapplyHistory(CurrentRegistration c,long u){super.appendReapplyHistory(c,u);checkpoint("history");}
        @Override public void saveReapplyIntent(CurrentRegistration c,long u,long e,Request r){super.saveReapplyIntent(c,u,e,r);checkpoint("request");}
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
        Flyway f=Flyway.configure().dataSource(ds).load();assertEquals(9,f.migrate().migrationsExecuted);f.validate();
        service=context.getBean(RegistrationWriteService.class);repository=context.getBean(FaultRepository.class);
        String schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        observer=new JdbcTemplate(new DriverManagerDataSource(ds.getUrl().replace("/"+schema+"?","/performance_schema?"),
            System.getenv("REGISTRATION_REAPPLY_OBSERVER_USER"),System.getenv("REGISTRATION_REAPPLY_OBSERVER_PASSWORD")));
        observer.setQueryTimeout(2);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void seed(){
        faultStage="";clock.set(NOW.plusNanos(999999));capture=false;entrants.clear();lockConnection.remove();
        for(String table:List.of("registration_request","registration_history","registration_current","registration_queue","event_cancellation_history","event_review_history","club_event","club_organizer","club","app_user"))jdbc.update("DELETE FROM "+table);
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
    Command reapply(String id){return new Command(1,1,new Request(id,Preconditions.cancelled(1,2)));}
    CurrentRegistration cancelled(){var c=service.register(command(1,"round1")).current().orElseThrow();jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=2 WHERE user_id=1");jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id) VALUES (?,1,2,'STUDENT_CANCEL','EFFECTIVE','CANCELLED',?,1)",c.id(),LocalDateTime.ofInstant(NOW,ZoneOffset.UTC));return c;}
    List<Map<String,Object>> oldHistoryAndRequests(){return snapshot().stream().filter(row->List.of("registration_history","registration_request").contains(row.get("table"))).toList();}
    void assertReapplyFields(CurrentRegistration c,String requestId,List<Map<String,Object>> old){
        assertTrue(snapshot().containsAll(old),"每条旧历史及完整旧请求关联必须逐字段保留");
        var h=jdbc.queryForMap("SELECT * FROM registration_history WHERE registration_id=? AND round_no=? AND action='REAPPLY'",c.id(),c.round());
        assertEquals(c.id(),((Number)h.get("registration_id")).longValue());assertEquals(c.round(),((Number)h.get("round_no")).longValue());assertEquals(c.version(),((Number)h.get("version_after")).longValue());assertEquals("REAPPLY",h.get("action"));assertEquals("CANCELLED",h.get("from_state"));assertEquals(c.state().name(),h.get("to_state"));assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),h.get("occurred_at"));assertEquals(1L,((Number)h.get("operator_user_id")).longValue());assertEquals(c.waitOrder(),h.get("wait_seq"));assertNull(h.get("reason"));assertNull(h.get("executor_type"));assertNull(h.get("trigger_source"));
        var r=jdbc.queryForMap("SELECT user_id,event_id,action,HEX(request_id) request_hex,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request WHERE registration_id=? AND success_round=?",c.id(),c.round());
        assertEquals(1L,((Number)r.get("user_id")).longValue());assertEquals(1L,((Number)r.get("event_id")).longValue());assertEquals("REGISTER",r.get("action"));assertEquals(HexFormat.of().formatHex(JdbcRegistrationRepository.requestBytes(requestId)).toUpperCase(Locale.ROOT),r.get("request_hex"));assertEquals("REAPPLY",r.get("intent_type"));assertEquals("CANCELLED",r.get("expected_state"));assertEquals(1L,((Number)r.get("expected_round")).longValue());assertEquals(2L,((Number)r.get("expected_version")).longValue());assertEquals(c.id(),((Number)r.get("registration_id")).longValue());assertEquals(c.round(),((Number)r.get("success_round")).longValue());assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),r.get("created_at"));
    }
    @Test void effectivePreservesHistoryAndAssociation(){var original=cancelled();var preserved=oldHistoryAndRequests();var result=service.register(reapply("round2"));assertEquals(Outcome.CREATED,result.outcome());var c=result.current().orElseThrow();assertReapplyFields(c,"round2",preserved);assertEquals(original.id(),c.id());assertEquals(2,c.round());assertEquals(3,c.version());assertEquals(ParticipationState.EFFECTIVE,c.state());assertEquals(3,count("registration_history"));assertEquals(2,count("registration_request"));assertEquals("REAPPLY",jdbc.queryForObject("SELECT intent_type FROM registration_request WHERE success_round=2",String.class));var before=snapshot();assertEquals(RegistrationDecision.Kind.EXISTING,service.register(reapply("round2")).decision().orElseThrow().kind());assertEquals(before,snapshot());}
    @Test void fullReapplyUsesNewTail(){cancelled();service.register(command(2,"seat"));service.register(command(3,"queue"));jdbc.update("UPDATE registration_queue SET last_seq=77");var preserved=oldHistoryAndRequests();var r=service.register(reapply("new-tail"));assertReapplyFields(r.current().orElseThrow(),"new-tail",preserved);assertEquals(78L,r.current().orElseThrow().waitOrder());assertEquals(2,r.current().orElseThrow().round());}
    @ParameterizedTest @ValueSource(strings={"closed","deadline","club","cancelled"}) void eligibilityRefusesWithoutWrites(String gate){cancelled();switch(gate){case "closed"->jdbc.update("UPDATE club_event SET registration_closed=TRUE");case "deadline"->clock.set(Instant.parse("2026-11-10T00:00:00Z"));case "club"->context.getBean(ClubService.class).disable(7);case "cancelled"->jdbc.update("UPDATE club_event SET lifecycle='CANCELLED'");}var before=snapshot();try{var r=service.register(reapply("blocked"));assertNotEquals(Outcome.CREATED,r.outcome());}catch(ClubFailure expected){}assertEquals(before,snapshot());}
    @Test void staleAndMismatchNeverWrite(){cancelled();service.register(reapply("round2"));var before=snapshot();for(var cmd:List.of(command(1,"round1"),command(1,"unknown-old"),new Command(1,1,new Request("round2",Preconditions.absent())))){assertNotEquals(Outcome.CREATED,service.register(cmd).outcome());assertEquals(before,snapshot());}}
    Command reapplyCommand(long user,String id){return reapply(id);}
    @ParameterizedTest @ValueSource(booleans={true,false}) void concurrentReapplyOnlyOnce(boolean sameRequest)throws Exception{cancelled();
        var manager=context.getBean(PlatformTransactionManager.class);var definition=new org.springframework.transaction.support.DefaultTransactionDefinition();definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var owner=manager.getTransaction(definition);var pool=Executors.newFixedThreadPool(2);List<Future<Result>> futures=new ArrayList<>();
        try{
            context.getBean(EventRegistrationAccess.class).lockForRegistration(1L);long ownerId=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);
            capture=true;var gate=new CountDownLatch(1);
            for(int i=1;i<=2;i++){final int n=i;futures.add(pool.submit(()->{assertTrue(gate.await(5,TimeUnit.SECONDS));return service.register(reapplyCommand(1,sameRequest?"same-reapply":"concurrent-reapply-"+n));}));}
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
            manager.commit(owner);var one=futures.get(0).get(10,TimeUnit.SECONDS);var two=futures.get(1).get(10,TimeUnit.SECONDS);assertEquals(1,List.of(one,two).stream().filter(r->r.outcome()==Outcome.CREATED).count());assertEquals(one.current(),two.current());assertEquals(1,count("registration_current"));assertEquals(3,count("registration_history"));assertEquals(2,count("registration_request"));
        }finally{capture=false;if(!owner.isCompleted())manager.rollback(owner);pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));lockConnection.remove();}}
    @ParameterizedTest @ValueSource(strings={"queue","current","history","request"}) void reapplyFailuresRollbackNonzeroQueue(String stage){cancelled();service.register(command(2,"seat"));service.register(command(3,"wait"));jdbc.update("UPDATE registration_queue SET last_seq=77");var before=snapshot();faultStage=stage;assertThrows(InjectedFailure.class,()->service.register(reapply("fault")));assertEquals(before,snapshot());faultStage="";assertEquals(78L,service.register(reapply("recovery")).current().orElseThrow().waitOrder());}
    @Test void laterRoundsRejectRegisteredAndUnregisteredOldReapply(){cancelled();var second=service.register(reapply("round2")).current().orElseThrow();jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=4 WHERE user_id=1");jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id) VALUES (?,2,4,'STUDENT_CANCEL','EFFECTIVE','CANCELLED',?,1)",second.id(),LocalDateTime.ofInstant(NOW,ZoneOffset.UTC));var third=service.register(new Command(1,1,new Request("round3",Preconditions.cancelled(2,4)))).current().orElseThrow();assertEquals(second.id(),third.id());assertEquals(3,third.round());assertEquals(5,third.version());assertEquals(5,count("registration_history"));assertEquals(3,count("registration_request"));var before=snapshot();for(String key:List.of("round2","unregistered-round2")){var r=service.register(reapply(key));assertNotEquals(Outcome.CREATED,r.outcome());assertNotEquals(RegistrationDecision.Kind.EXISTING,r.decision().orElseThrow().kind());assertEquals(before,snapshot());}}
}
