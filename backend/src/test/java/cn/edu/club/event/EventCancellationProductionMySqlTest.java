package cn.edu.club.event;

import cn.edu.club.security.*;
import cn.edu.club.club.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.*;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="C_CANCELLATION_MYSQL_TEST",matches="true")
class EventCancellationProductionMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc,observer; static String schema;
    static EventCancellationService service; static EventCreationRepository events; static ProbeCancellationRepository audits;
    static cn.edu.club.registration.application.EventRegistrationInvalidationService adapter; static TransactionTemplate tx; static long adminId,clubId;
    static MockMvc queryMvc; static long studentId;
    
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123Z");
    static class ProbeCancellationRepository extends EventCancellationRepository {
        boolean failResult;
        ProbeCancellationRepository(JdbcTemplate jdbc,EventCreationRepository events){super(jdbc,events);}
        @Override public Optional<Cancellation> latest(long id){var result=super.latest(id);if(failResult && result.isPresent())throw new IllegalStateException("result read failure");return result;}
    }
    @Configuration @EnableTransactionManagement(proxyTargetClass=true) static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean EventCreationRepository events(JdbcTemplate jdbc){return new EventCreationRepository(jdbc);}
        @Bean ProbeCancellationRepository audits(JdbcTemplate jdbc,EventCreationRepository events){return new ProbeCancellationRepository(jdbc,events);}
        @Bean cn.edu.club.registration.persistence.JdbcRegistrationRepository registrations(JdbcTemplate j){return new cn.edu.club.registration.persistence.JdbcRegistrationRepository(j);}
        @Bean cn.edu.club.registration.application.RegistrationWriteService writes(EventRegistrationAccess e,BusinessTime t,cn.edu.club.registration.persistence.JdbcRegistrationRepository r,ClubService c){return new cn.edu.club.registration.application.RegistrationWriteService(e,t,r,c);}
        @Bean cn.edu.club.registration.persistence.CapacityPromotionRepository promotions(JdbcTemplate j){return new cn.edu.club.registration.persistence.CapacityPromotionRepository(j);}
        @Bean cn.edu.club.registration.application.RegistrationCapacityService capacityAdapter(EventRegistrationAccess e,ClubService c,AccessAuthorizer a,BusinessTime t,cn.edu.club.registration.persistence.JdbcRegistrationRepository r,JdbcTemplate j,cn.edu.club.registration.persistence.CapacityPromotionRepository p){return new cn.edu.club.registration.application.RegistrationCapacityService(e,c,a,t,r,j,p);}
        @Bean EventRegistrationAccess eventAccess(JdbcTemplate j){return new JdbcEventRegistrationAccess(j);}
        @Bean cn.edu.club.registration.application.EventRegistrationInvalidationService adapter(JdbcTemplate j,EventRegistrationAccess e,AccessAuthorizer a){return new cn.edu.club.registration.application.EventRegistrationInvalidationService(j,e,a);}
        @Bean CurrentUserProvider current(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider current){return new AccessAuthorizer(current);}
        @Bean ClubRepository clubRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean BusinessTime time(){return new BusinessTime(Clock.fixed(NOW,ZoneOffset.UTC));}
        @Bean ObjectMapper mapper(){return new ObjectMapper().findAndRegisterModules();}
        @Bean EventReviewRepository reviewRepository(JdbcTemplate jdbc){return new EventReviewRepository(jdbc);}
        @Bean EventReviewService reviews(EventCreationRepository events,EventReviewRepository reviews,AccessAuthorizer access,BusinessTime time,ObjectMapper mapper){return new EventReviewService(events,reviews,null,access,time,mapper);}
        @Bean EventCancellationService service(EventCreationRepository events,ProbeCancellationRepository audits,EventReviewService reviews,ObjectProvider<EventCancellationRegistrationPort> adapters,AccessAuthorizer access,BusinessTime time,ObjectMapper mapper){return new EventCancellationService(events,audits,reviews,adapters,access,time,mapper);}
        @Bean StudentEventQueryRepository studentQueries(JdbcTemplate jdbc){return new StudentEventQueryRepository(jdbc);}
        @Bean StudentEventQueryService studentQueryService(StudentEventQueryRepository queries,AccessAuthorizer access,BusinessTime time){return new StudentEventQueryService(queries,access,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_cancellation_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("Only isolated local test database allowed");
        Flyway.configure().dataSource(url,System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD")).load().migrate();
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);events=context.getBean(EventCreationRepository.class);service=context.getBean(EventCancellationService.class);audits=context.getBean(ProbeCancellationRepository.class);adapter=context.getBean(cn.edu.club.registration.application.EventRegistrationInvalidationService.class);schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        observer=new JdbcTemplate(new DriverManagerDataSource(url.replace("/"+schema+"?","/performance_schema?"),System.getenv("CLUB_MANAGEMENT_OBSERVER_USER"),System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD")));tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        audits.failResult=false;
        for(String table:List.of("registration_request","registration_history","registration_current","registration_queue","event_cancellation_history","event_review_history","club_organizer","club_event","club","app_user")) {
            if(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",Integer.class,table)>0)jdbc.update("DELETE FROM "+table);
        }
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('admin',?,'ADMIN')",new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString()));adminId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='admin'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT 'query_student',password_hash,'STUDENT' FROM app_user WHERE user_id=?",adminId);
        studentId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='query_student'",Long.class);
        jdbc.update("INSERT INTO club(name,status) VALUES ('Fixture club','DISABLED')");clubId=jdbc.queryForObject("SELECT club_id FROM club WHERE name='Fixture club'",Long.class);
    }
    static <T>T asAdmin(Supplier<T> action){
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=new AuthenticatedUser(adminId,"admin","",UserRole.ADMIN,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    long event(){jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed) VALUES (?,'Fixture','text','L','2020-01-03','2020-01-02',3,'2020-01-01','PUBLISHED',TRUE)",clubId);return jdbc.queryForObject("SELECT MAX(event_id) FROM club_event",Long.class);}
    JsonNode reason(String value){return context.getBean(ObjectMapper.class).createObjectNode().put("reason",value);}
    EventCancellationService.Detail detail(long id){return asAdmin(()->service.read(id));}
    EventCancellationService.Detail cancel(long id,String reason,String token){return asAdmin(()->service.cancel(id,reason(reason),token));}
    long count(String table,long id){return jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE event_id=?",Long.class,id);}
    void seed(long id){int n=0;for(String state:List.of("EFFECTIVE","PROMOTED","WAITLISTED","CANCELLED")){jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT ?,password_hash,'STUDENT' FROM app_user WHERE user_id=?","s"+(++n),adminId);long user=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",Long.class,"s"+n);jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,1,1,?,'2030-01-01',?)",id,user,state,state.equals("WAITLISTED")?9:null);}
        jdbc.update("INSERT INTO registration_queue(event_id,last_seq) VALUES (?,77)",id);jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST(CONCAT('r',registration_id) AS BINARY),'FIRST','ABSENT',registration_id,round_no,registered_at FROM registration_current");}
    List<Map<String,Object>> requests(){return jdbc.queryForList("SELECT user_id,event_id,action,HEX(request_id) request_hex,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id");}
    List<Map<String,Object>> snapshot(){var result=new ArrayList<Map<String,Object>>();for(String table:List.of("club_event","registration_current","registration_history","registration_queue","event_cancellation_history"))result.addAll(jdbc.queryForList("SELECT * FROM "+table+" ORDER BY 1"));result.addAll(jdbc.queryForList("SELECT user_id,event_id,action,HEX(request_id) request_hex,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id"));return result;}
    @Test void startupResidualRejects(){long id=event();seed(id);jdbc.update("UPDATE club_event SET lifecycle='CANCELLED' WHERE event_id=?",id);assertThrows(RuntimeException.class,()->new cn.edu.club.registration.application.EventRegistrationInvalidationService(jdbc,context.getBean(EventRegistrationAccess.class),context.getBean(AccessAuthorizer.class)));}
    @Test void mixedAndRepeat(){long id=event();seed(id);jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,reason) SELECT registration_id,1,1,'STUDENT_CANCEL','EFFECTIVE','CANCELLED','2030-01-01',user_id,'student-original' FROM registration_current WHERE state='CANCELLED'");var studentHistory=jdbc.queryForList("SELECT * FROM registration_history WHERE action='STUDENT_CANCEL'");var requests=requests();var original=jdbc.queryForList("SELECT registration_id,state,wait_seq FROM registration_current WHERE state IN ('EFFECTIVE','PROMOTED','WAITLISTED') ORDER BY registration_id");var cancelled=cancel(id,"公开原因",detail(id).cancellationToken());assertEquals(77,jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=?",Integer.class,id));for(var old:original){var h=jdbc.queryForMap("SELECT * FROM registration_history WHERE registration_id=? AND action='EVENT_CANCEL'",old.get("registration_id"));assertEquals(old.get("wait_seq"),h.get("wait_seq"));assertEquals(old.get("wait_seq"),jdbc.queryForMap("SELECT wait_seq FROM registration_current WHERE registration_id=?",old.get("registration_id")).get("wait_seq"));assertEquals(old.get("state"),h.get("from_state"));assertEquals("EVENT_INVALIDATED",h.get("to_state"));assertEquals(1,((Number)h.get("round_no")).intValue());assertEquals(2,((Number)h.get("version_after")).intValue());assertEquals(adminId,((Number)h.get("operator_user_id")).longValue());assertEquals("公开原因",h.get("reason"));assertEquals(LocalDateTime.ofInstant(cancelled.cancellation().cancelledAt(),ZoneOffset.UTC),h.get("occurred_at"));assertEquals(NOW,cancelled.cancellation().cancelledAt());}assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='EVENT_INVALIDATED' AND version_no=2 AND round_no=1",Integer.class));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='CANCELLED' AND version_no=1",Integer.class));assertEquals(studentHistory,jdbc.queryForList("SELECT * FROM registration_history WHERE action='STUDENT_CANCEL'"));assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='EVENT_CANCEL' AND reason='公开原因' AND operator_user_id=?",Integer.class,adminId));assertEquals(requests,requests());for(var row:jdbc.queryForList("SELECT executor_type,trigger_source FROM registration_history WHERE action='EVENT_CANCEL'")){assertNull(row.get("executor_type"));assertNull(row.get("trigger_source"));}assertEquals(1,context.getBeansOfType(RegistrationCapacitySupport.class).size());assertEquals(1,context.getBeansOfType(EventCancellationRegistrationPort.class).size());assertTrue(new StudentEventQueryRepository(jdbc).findDetail(id).isEmpty());var before=snapshot();cancel(id,"其他原因",null);assertEquals(before,snapshot());}
    @Test void laterRoundPreservesAllRequestFields(){long id=event();seed(id);long registration=jdbc.queryForObject("SELECT registration_id FROM registration_current WHERE state='WAITLISTED'",Long.class);jdbc.update("UPDATE registration_current SET round_no=3,version_no=7 WHERE registration_id=?",registration);jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST('round3' AS BINARY),'REAPPLY','CANCELLED',1,2,registration_id,3,'2030-01-01' FROM registration_current WHERE registration_id=?",registration);var before=requests();cancel(id,"later round",detail(id).cancellationToken());var current=jdbc.queryForMap("SELECT * FROM registration_current WHERE registration_id=?",registration);assertEquals(3,((Number)current.get("round_no")).intValue());assertEquals(8,((Number)current.get("version_no")).intValue());assertEquals(9,((Number)current.get("wait_seq")).intValue());var history=jdbc.queryForMap("SELECT * FROM registration_history WHERE registration_id=? AND action='EVENT_CANCEL'",registration);assertEquals(3,((Number)history.get("round_no")).intValue());assertEquals(8,((Number)history.get("version_after")).intValue());assertEquals(current.get("wait_seq"),history.get("wait_seq"));assertEquals(before,requests());}
    @Test void emptyAndLegacy(){long id=event();cancel(id,"empty",detail(id).cancellationToken());assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));long legacy=event();jdbc.update("UPDATE club_event SET lifecycle='CANCELLED',public_cancellation_reason='legacy' WHERE event_id=?",legacy);var before=snapshot();cancel(legacy,"other",null);assertEquals(before,snapshot());}
    @Test void historyAndAuditAndProjectionRollback(){for(String stage:List.of("registration_current","registration_history","event_cancellation_history","projection")){long id=event();seed(id);var before=snapshot();if(stage.equals("projection"))audits.failResult=true;else if(stage.equals("registration_current"))jdbc.execute("CREATE TRIGGER inject_failure BEFORE UPDATE ON registration_current FOR EACH ROW BEGIN IF NEW.state='EVENT_INVALIDATED' AND OLD.state='PROMOTED' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected second row'; END IF; END");else jdbc.execute("CREATE TRIGGER inject_failure BEFORE INSERT ON "+stage+" FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected'");try{assertThrows(RuntimeException.class,()->cancel(id,"reason",detail(id).cancellationToken()));assertEquals(before,snapshot());}finally{audits.failResult=false;if(!stage.equals("projection"))jdbc.execute("DROP TRIGGER inject_failure");}jdbc.update("DELETE FROM registration_request");jdbc.update("DELETE FROM registration_current");jdbc.update("DELETE FROM registration_queue");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM app_user WHERE username LIKE 's%'");}}
    cn.edu.club.registration.application.RegistrationWriteService.Result register(long id){return context.getBean(cn.edu.club.registration.application.RegistrationWriteService.class).register(new cn.edu.club.registration.application.RegistrationWriteService.Command(studentId,id,new cn.edu.club.registration.domain.RegistrationFacts.Request("concurrent",cn.edu.club.registration.domain.RegistrationFacts.Preconditions.absent())));}
    @Test void registrationCancellationBothOrders() throws Exception{for(boolean registerFirst:List.of(true,false)){long id=event();jdbc.update("UPDATE club SET status='ACTIVE' WHERE club_id=?",clubId);jdbc.update("UPDATE club_event SET deadline='2031-01-01',starts_at='2031-01-02',registration_closed=FALSE WHERE event_id=?",id);var token=detail(id).cancellationToken();var pool=Executors.newSingleThreadExecutor();var ref=new java.util.concurrent.atomic.AtomicReference<Future<?>>();try{tx.execute(st->{long owner=connectionId();jdbc.queryForList("SELECT event_id FROM club_event WHERE event_id=? FOR UPDATE",id);if(registerFirst)assertEquals(cn.edu.club.registration.application.RegistrationWriteService.Outcome.CREATED,register(id).outcome());else cancel(id,"cancel-first",token);var conn=new CompletableFuture<Long>();var f=submitWaiting(pool,conn,()->registerFirst?cancel(id,"register-first",token):register(id));ref.set(f);confirmLockWait(registerFirst?"register-before-cancel":"cancel-before-register",owner,conn,f,"club_event",id);return null;});ref.get().get(10,TimeUnit.SECONDS);}finally{stop(pool);}assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE event_id=? AND state IN ('EFFECTIVE','PROMOTED','WAITLISTED')",Integer.class,id));}}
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
                    System.out.println("EVENT_CANCELLATION_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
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

