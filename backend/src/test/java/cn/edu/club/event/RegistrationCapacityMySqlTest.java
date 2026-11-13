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

@EnabledIfEnvironmentVariable(named="C_CAPACITY_MYSQL_TEST",matches="true")
class RegistrationCapacityMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc, observer; static String schema; static ClubService clubs; static EventCreationService events;
    static PendingEventEditService editor; static EventCapacityService capacity; static cn.edu.club.registration.application.RegistrationCapacityService adapter; static TransactionTemplate tx; static long userId, clubId; static ProbeClock clock;
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString());
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123999999Z");
    static class ProbeClock extends Clock {
        volatile Runnable probe=()->{}; volatile Instant value=NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){probe.run();return value;}
    }
    @Configuration @EnableTransactionManagement(proxyTargetClass=true) static class Config {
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
        @Bean cn.edu.club.registration.persistence.JdbcRegistrationRepository rr(JdbcTemplate j){return new cn.edu.club.registration.persistence.JdbcRegistrationRepository(j);}
        @Bean cn.edu.club.registration.persistence.CapacityPromotionRepository pr(JdbcTemplate j){return new cn.edu.club.registration.persistence.CapacityPromotionRepository(j);}
        @Bean EventRegistrationAccess ea(JdbcTemplate j){return new JdbcEventRegistrationAccess(j);}
        @Bean cn.edu.club.registration.application.RegistrationCapacityService adapter(EventRegistrationAccess e,ClubService c,AccessAuthorizer a,BusinessTime t,cn.edu.club.registration.persistence.JdbcRegistrationRepository r,JdbcTemplate j,cn.edu.club.registration.persistence.CapacityPromotionRepository p){return new cn.edu.club.registration.application.RegistrationCapacityService(e,c,a,t,r,j,p);}
        @Bean EventCapacityService capacity(EventCreationRepository r,ClubService c,AccessAuthorizer a,BusinessTime t,cn.edu.club.registration.application.RegistrationCapacityService p){return new EventCapacityService(r,c,a,t,List.of(p));}
        @Bean EventCreationService events(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new EventCreationService(repo,clubs,access,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_capacity_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许本机隔离测试库");
        Flyway.configure().dataSource(url,System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD")).load().migrate();context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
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
        clubs=context.getBean(ClubService.class);events=context.getBean(EventCreationService.class);clock=context.getBean(ProbeClock.class);
        editor=context.getBean(PendingEventEditService.class);capacity=context.getBean(EventCapacityService.class);adapter=context.getBean(cn.edu.club.registration.application.RegistrationCapacityService.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        clock.probe=()->{};clock.value=NOW;jdbc.update("DELETE FROM registration_request");jdbc.update("DELETE FROM registration_history");jdbc.update("DELETE FROM registration_current");jdbc.update("DELETE FROM registration_queue");jdbc.update("DELETE FROM club_organizer");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");jdbc.update("DELETE FROM app_user");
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
    @Test void fifoAudit(){var initial=published();jdbc.update("UPDATE club_event SET capacity=2 WHERE event_id=?",initial.eventId());var e=asManager(()->events.read(initial.eventId()));registration(e.eventId(),"EFFECTIVE",1);registration(e.eventId(),"PROMOTED",2);registration(e.eventId(),"WAITLISTED",9);registration(e.eventId(),"WAITLISTED",40);assertEquals(2,asManager(()->capacity.read(e.eventId())).occupied());assertThrows(EventInputFailure.class,()->adjust(e,1));jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST(CONCAT('r',registration_id) AS BINARY),'FIRST','ABSENT',registration_id,round_no,registered_at FROM registration_current");var requests=jdbc.queryForList("SELECT user_id,event_id,HEX(request_id) AS request_hex,registration_id,success_round FROM registration_request ORDER BY registration_id");var r=adjust(e,3);assertEquals(requests,jdbc.queryForList("SELECT user_id,event_id,HEX(request_id) AS request_hex,registration_id,success_round FROM registration_request ORDER BY registration_id"));assertEquals(1,jdbc.queryForObject("SELECT round_no FROM registration_current WHERE wait_seq=9",Integer.class));assertThrows(RuntimeException.class,()->jdbc.update("UPDATE registration_history SET executor_type=NULL WHERE action='PROMOTE'"));assertEquals(3,r.occupied());assertEquals("PROMOTED",jdbc.queryForObject("SELECT state FROM registration_current WHERE wait_seq=9",String.class));var h=jdbc.queryForMap("SELECT * FROM registration_history");assertEquals("SYSTEM",h.get("executor_type"));assertEquals("CAPACITY_INCREASE",h.get("trigger_source"));assertEquals(userId,((Number)h.get("operator_user_id")).longValue());assertEquals(2,((Number)h.get("version_after")).intValue());adjust(asManager(()->events.read(e.eventId())),3);assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));assertEquals(4,adjust(asManager(()->events.read(e.eventId())),10).occupied());var detail=new StudentEventQueryRepository(jdbc).findDetail(e.eventId()).orElseThrow();assertEquals(4,detail.occupied());assertEquals(10,detail.capacity());}
    @Test void closedAndDeadline(){var e=published();registration(e.eventId(),"WAITLISTED",8);jdbc.update("UPDATE club_event SET registration_closed=TRUE WHERE event_id=?",e.eventId());var last=asManager(()->events.read(e.eventId()));adjust(last,11);assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));clock.value=e.deadline();assertThrows(RuntimeException.class,()->adjust(last,12));}
    @Test void rollback(){var e=published();registration(e.eventId(),"WAITLISTED",8);jdbc.execute("CREATE TRIGGER fail_promotion BEFORE INSERT ON registration_history FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected'");try{assertThrows(RuntimeException.class,()->adjust(e,11));assertEquals(e.capacity(),jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));assertEquals("WAITLISTED",jdbc.queryForObject("SELECT state FROM registration_current",String.class));assertEquals(1,jdbc.queryForObject("SELECT version_no FROM registration_current",Integer.class));}finally{jdbc.execute("DROP TRIGGER fail_promotion");}}
    @Test void waitAcrossDeadline() throws Exception{var e=published();registration(e.eventId(),"WAITLISTED",8);long key=jdbc.queryForObject("SELECT registration_id FROM registration_current",Long.class);var pool=Executors.newSingleThreadExecutor();var pending=new java.util.concurrent.atomic.AtomicReference<Future<?>>();try{tx.execute(st->{long owner=connectionId();jdbc.queryForList("SELECT * FROM registration_current WHERE registration_id=? FOR UPDATE",key);var conn=new CompletableFuture<Long>();var f=submitWaiting(pool,conn,()->adjust(e,11));pending.set(f);confirmLockWait("promotion-deadline",owner,conn,f,"registration_current",key);clock.value=e.deadline();return null;});assertThrows(ExecutionException.class,()->pending.get().get(10,TimeUnit.SECONDS));}finally{stop(pool);}assertEquals(e.capacity(),jdbc.queryForObject("SELECT capacity FROM club_event",Integer.class));assertEquals("WAITLISTED",jdbc.queryForObject("SELECT state FROM registration_current",String.class));}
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





