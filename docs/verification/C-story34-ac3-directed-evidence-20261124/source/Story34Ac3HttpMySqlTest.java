package cn.edu.club.registration;

import cn.edu.club.registration.persistence.MyRegistrationsRepository;
import cn.edu.club.security.LoginAuthentication;
import cn.edu.club.security.AuthenticatedUser;
import cn.edu.club.security.SessionRevocationService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import static org.junit.jupiter.api.Assertions.*;

/** 真实Boot、网络HTTP、Session与隔离MySQL；学生取消历史为合法受控夹具。 */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({Story34Ac3HttpMySqlTest.Probes.class,Story34Ac3HttpMySqlTest.ReceiptProbe.class,Story34Ac3HttpMySqlTest.ReverseProbe.class,Story34Ac3HttpMySqlTest.CapacityObservation.class})
@DirtiesContext
@EnabledIfEnvironmentVariable(named="STUDENT_CANCELLATION_HTTP_MYSQL_TEST",matches="true")
class Story34Ac3HttpMySqlTest {
    static volatile List<Map<String,Object>> capacityLockedSnapshot; static volatile int capacityLockedOccupied;
    static volatile Instant testNow=Instant.parse("2030-01-01T00:00:00.123Z");
    static final ObjectMapper JSON=new ObjectMapper();
    static final String PASSWORD=UUID.randomUUID().toString();
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(PASSWORD);
    static volatile String probe=""; static volatile long rrConnection; static volatile boolean rcCompleted;
    static volatile CountDownLatch reached=new CountDownLatch(0),release=new CountDownLatch(0);
    static final AtomicBoolean observedRR=new AtomicBoolean();
    @Autowired JdbcTemplate jdbc;
    @LocalServerPort int port;
    @Autowired SessionRevocationService sessions;
    static volatile jakarta.servlet.http.HttpSession lastSeenSession;
    static volatile long capturedOwner;
    static volatile String capturedContext;
    static final AtomicBoolean meClaimed=new AtomicBoolean();
    static void capturePrincipal(){var auth=SecurityContextHolder.getContext().getAuthentication();assertInstanceOf(LoginAuthentication.class,auth);capturedOwner=((AuthenticatedUser)auth.getPrincipal()).userId();capturedContext=((LoginAuthentication)auth).authContext();}
    static void pause(){reached.countDown();try{assertTrue(release.await(15,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}}
    @DynamicPropertySource static void database(DynamicPropertyRegistry p){
        String url=System.getenv("STUDENT_CANCELLATION_HTTP_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_student_cancellation_http_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("只允许随机新隔离库");
        p.add("spring.datasource.url",()->url);p.add("spring.datasource.username",()->System.getenv("STUDENT_CANCELLATION_HTTP_TEST_USER"));p.add("spring.datasource.password",()->System.getenv("STUDENT_CANCELLATION_HTTP_TEST_PASSWORD"));
    }
    @TestConfiguration static class Probes {
        @Bean @Primary Clock clock(){return new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId z){return this;} public Instant instant(){return testNow;}};}
        @Bean WebMvcConfigurer captureMe(){return new WebMvcConfigurer(){@Override public void addInterceptors(InterceptorRegistry registry){registry.addInterceptor(new HandlerInterceptor(){@Override public boolean preHandle(HttpServletRequest r,HttpServletResponse s,Object handler){if(r.getServletPath().equals("/api/auth/me"))lastSeenSession=r.getSession(false);if((("GET".equals(r.getMethod())&&r.getServletPath().equals("/api/auth/me")&&probe.equals("me"))||("POST".equals(r.getMethod())&&r.getServletPath().endsWith("/registrations/cancel")&&probe.equals("cancel")))&&meClaimed.compareAndSet(false,true)){capturePrincipal();pause();}return true;}});}};}
        @Bean @Primary MyRegistrationsRepository repository(JdbcTemplate jdbc){return new MyRegistrationsRepository(jdbc){
            void waitAt(String point){
                jdbc.execute((ConnectionCallback<Void>) c->{assertFalse(c.getAutoCommit());assertTrue(c.isReadOnly());assertEquals(java.sql.Connection.TRANSACTION_REPEATABLE_READ,c.getTransactionIsolation());observedRR.set(true);return null;});
                if(!point.equals(probe))return;
                capturePrincipal();pause();
            }
            @Override public long count(long user,String state){long n=super.count(user,state);waitAt("list");return n;}
            @Override public long historyCount(long user,long id){long n=super.historyCount(user,id);waitAt("detail");return n;}
        };}
    }
    @TestConfiguration static class ReceiptProbe {
        @Bean @Primary cn.edu.club.registration.persistence.RegistrationViewRepository viewProbe(JdbcTemplate jdbc){
            return new cn.edu.club.registration.persistence.RegistrationViewRepository(jdbc){
                @Override public Optional<cn.edu.club.registration.application.RegistrationView> find(long user,long event){
                    var result=super.find(user,event);
                    if(probe.equals("new-first")&&user==102)pause();
                    if((probe.equals("rr-check")||probe.equals("receipt"))&&org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly())jdbc.execute((ConnectionCallback<Void>)connection->{assertTrue(connection.isReadOnly());assertEquals(java.sql.Connection.TRANSACTION_REPEATABLE_READ,connection.getTransactionIsolation());assertEquals(rrConnection,jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class));return null;});
                    if(probe.equals("projection"))throw new IllegalStateException("injected projection");return result;
                }
            };
        }
        @Bean @Primary cn.edu.club.registration.persistence.CancellationRepository cancellationProbe(JdbcTemplate jdbc){
            return new cn.edu.club.registration.persistence.CancellationRepository(jdbc){
                @Override public Optional<Receipt> find(long user,String key){
                    var result=super.find(user,key);
                    if((probe.equals("rr-check")||probe.equals("receipt"))&&result.isPresent()&&org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()){
                        jdbc.execute((ConnectionCallback<Void>)connection->{assertTrue(rcCompleted,"RC必须在RR确认前已完成");assertTrue(connection.isReadOnly());assertEquals(java.sql.Connection.TRANSACTION_REPEATABLE_READ,connection.getTransactionIsolation());rrConnection=jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class);return null;});
                    }
                    return result;
                }
                @Override public Receipt cancel(long user,long event,cn.edu.club.registration.domain.RegistrationFacts.CurrentRegistration current,String key,String reason,Instant now){
                    var receipt=super.cancel(user,event,current,key,reason,now);
                    org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization(){
                        @Override public void afterCompletion(int status){if(status==STATUS_COMMITTED)rcCompleted=true;}
                    });
                    if(probe.equals("receipt"))pause();
                    return receipt;
                }
            };
        }
    }
    @TestConfiguration static class ReverseProbe {
        @Bean @Primary cn.edu.club.event.EventCancellationRepository eventCancelProbe(JdbcTemplate jdbc,cn.edu.club.event.EventCreationRepository events){
            return new cn.edu.club.event.EventCancellationRepository(jdbc,events){
                @Override public void append(long id,long actor,Instant now,String reason,String snapshot){super.append(id,actor,now,reason,snapshot);if(probe.equals("event-first"))pause();}
            };
        }
    }
    @TestConfiguration static class CapacityObservation {
 @Bean static org.springframework.beans.factory.config.BeanPostProcessor connectionObserver(){return new org.springframework.beans.factory.config.BeanPostProcessor(){
 public Object postProcessAfterInitialization(Object bean,String name){if(!(bean instanceof javax.sql.DataSource ds))return bean;
 return java.lang.reflect.Proxy.newProxyInstance(ds.getClass().getClassLoader(),new Class[]{javax.sql.DataSource.class},(p,m,args)->{
 Object result;try{result=m.invoke(ds,args);}catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
 if(!(result instanceof java.sql.Connection conn))return result;
 return java.lang.reflect.Proxy.newProxyInstance(conn.getClass().getClassLoader(),new Class[]{java.sql.Connection.class},(cp,cm,ca)->{
 if(cm.getName().equals("prepareStatement")&&ca[0] instanceof String sql&&sql.toUpperCase().contains("FOR UPDATE")&&sql.contains("club_event")){
 var attrs=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
 if(attrs instanceof org.springframework.web.context.request.ServletRequestAttributes ra){String key=ra.getRequest().getHeader("X-AC3-Request");if(key!=null){
 try(var st=conn.createStatement();var rs=st.executeQuery("SELECT CONNECTION_ID()")){rs.next();connections.put(key,rs.getLong(1));}
 assertFalse(conn.getAutoCommit());assertEquals(java.sql.Connection.TRANSACTION_READ_COMMITTED,conn.getTransactionIsolation());}}
 }
 try{return cm.invoke(conn,ca);}catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
 });});}};}
 @Bean @Primary cn.edu.club.event.EventCreationRepository observeLock(JdbcTemplate j){return new cn.edu.club.event.EventCreationRepository(j){
 @Override public Optional<Event> lock(long id){var result=super.lock(id);var attrs=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();if(attrs instanceof org.springframework.web.context.request.ServletRequestAttributes ra&&"PATCH /api/manager/events/1/capacity".equals(ra.getRequest().getHeader("X-AC3-Request"))){capacityLockedSnapshot=businessSnapshot(j);}return result;}};}
 @Bean @Primary cn.edu.club.event.EventCapacityService observedCapacity(cn.edu.club.event.EventCreationRepository e,cn.edu.club.club.ClubService c,cn.edu.club.security.AccessAuthorizer a,cn.edu.club.time.BusinessTime t,List<cn.edu.club.event.RegistrationCapacitySupport> ports,JdbcTemplate j){return new cn.edu.club.event.EventCapacityService(e,c,a,t,ports){
 @Override public Snapshot adjust(long id,JsonNode body,String token){
 try{return super.adjust(id,body,token);}catch(cn.edu.club.event.EventInputFailure failure){
 capacityLockedOccupied=j.queryForObject("SELECT COUNT(*) FROM registration_current WHERE event_id=1 AND state IN ('EFFECTIVE','PROMOTED')",Integer.class);
 assertEquals(capacityLockedSnapshot,businessSnapshot(j));throw failure;}
 }};}
 }
 static final Map<String,Long> connections=new ConcurrentHashMap<>();

 static List<Map<String,Object>> businessSnapshot(JdbcTemplate j){var all=new ArrayList<Map<String,Object>>();for(String t:List.of("registration_admin_remediation","registration_cancellation_request","registration_current","registration_history","registration_request","registration_queue","club_event","event_cancellation_history","event_review_history"))for(var row:j.queryForList("SELECT * FROM "+t+" ORDER BY 1,2")){var copy=new LinkedHashMap<String,Object>();copy.put("table",t);row.forEach((k,v)->copy.put(k,v instanceof byte[] bytes?HexFormat.of().formatHex(bytes):v));all.add(copy);}return all;}
    @BeforeEach void reset(){
        rcCompleted=false;rrConnection=0;testNow=Instant.parse("2030-01-01T00:00:00.123Z");probe="";release.countDown();observedRR.set(false);meClaimed.set(false);capturedOwner=0;capturedContext=null;lastSeenSession=null;
        for(String t:List.of("registration_admin_remediation","registration_cancellation_request","registration_request","registration_history","registration_current","registration_queue","event_cancellation_history","event_review_history","club_event","club_organizer","club","app_user"))jdbc.update("DELETE FROM "+t);
        for(int id:List.of(101,102,103))jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,'STUDENT')",id,"s32"+id,HASH);
        for(int id:List.of(201,202))jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,?)",id,"s32"+id,HASH,id==201?"ADMIN":"CLUB_MANAGER");
        jdbc.update("INSERT INTO club(club_id,name) VALUES (7,'查询社团'),(8,'另一社团')");
        jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (202,7)");
        for(int id=1;id<=6;id++)event(id,id==6?8:7);
        assertEquals(List.of("1","2","3","4","5","6","7","8","9","10","11"),jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success=true AND version IS NOT NULL ORDER BY installed_rank",String.class));
    }
    void event(long id,long club){jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,title,content,location,starts_at,deadline,capacity,created_at) VALUES (?,?,'PUBLISHED',?,'内容','教室','2030-01-03','2030-01-02',2,'2029-12-01')",id,club,"活动"+id);}
    void current(long id,long event,long user,String state,Long seq){jdbc.update("INSERT INTO registration_current(registration_id,event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,?,1,1,?,'2030-01-01 00:00:00.123',?)",id,event,user,state,seq);}
    void history(long id,long round,long version,String action,String from,String to,String reason){jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,reason) VALUES (?,?,?,?,?,?,'2030-01-01 00:00:00.123',101,?)",id,round,version,action,from,to,reason);}
    record Response(int status,JsonNode json,HttpHeaders headers){}
    class Client {
        final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();String csrf;
        Response send(String method,String path,String body,String ifMatch)throws Exception{
            var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(20));
            if(probe.equals("receipt"))b.header("X-AC3-Request",method+" "+path);if(csrf!=null)b.header("X-CSRF-TOKEN",csrf);if(body!=null)b.header("Content-Type","application/json");if(ifMatch!=null)b.header("If-Match",ifMatch);
            var r=http.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if(path.startsWith("/api/registrations/me")||path.equals("/api/auth/me"))assertTrue(r.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
            return new Response(r.statusCode(),r.body().isEmpty()?null:JSON.readTree(r.body()),r.headers());
        }
        Response get(String p)throws Exception{return send("GET",p,null,null);}
        void login(int id)throws Exception{csrf=get("/api/auth/csrf").json().get("token").asText();assertEquals(200,send("POST","/api/auth/login",JSON.writeValueAsString(Map.of("username","s32"+id,"password",PASSWORD)),null).status());csrf=get("/api/auth/csrf").json().get("token").asText();assertEquals(""+id,get("/api/auth/me").json().get("userId").asText());}
    }
    Client client(int id)throws Exception{var c=new Client();c.login(id);return c;}
    JsonNode data(Response r){assertEquals(200,r.status(),()->String.valueOf(r.json()));return r.json().get("data");}
    List<Map<String,Object>> snapshot(){var all=new ArrayList<Map<String,Object>>();for(String t:List.of("registration_admin_remediation","registration_cancellation_request","registration_current","registration_history","registration_request","registration_queue","club_event","event_cancellation_history","event_review_history"))for(var row:jdbc.queryForList("SELECT * FROM "+t+" ORDER BY 1,2")){var copy=new LinkedHashMap<String,Object>();copy.put("table",t);row.forEach((k,v)->copy.put(k,v instanceof byte[] bytes?HexFormat.of().formatHex(bytes):v));all.add(copy);}return all;}
    static Set<String> fields(JsonNode n){var names=new HashSet<String>();n.fieldNames().forEachRemaining(names::add);return names;}

    void cancelAndRepeatAreAtomic(String state)throws Exception {
        current(11,1,101,state,state.equals("WAITLISTED")?1L:null);
        var c=client(101);
        var context=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();
        String body=JSON.writeValueAsString(Map.of("requestId","cancel","expectedRound","1","expectedVersion","1","reason","原因"));
        var r=c.send("POST","/api/events/1/registrations/cancel",body,null);
        assertEquals(200,r.status(),r.json().toString());
        assertEquals("REGISTRATION_CANCELLED",r.json().get("code").asText());
        assertEquals(context,r.headers().firstValue("X-Auth-Context").orElseThrow());
        assertTrue(r.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertEquals("CANCELLED",jdbc.queryForObject("SELECT state FROM registration_current WHERE registration_id=11",String.class));
        assertEquals(2,jdbc.queryForObject("SELECT version_no FROM registration_current WHERE registration_id=11",Integer.class));
        var before=snapshot();
        var retry=c.send("POST","/api/events/1/registrations/cancel",body,null);
        assertEquals(200,retry.status());
        assertEquals("CANCELLATION_CONFIRMED",retry.json().get("code").asText());
        assertEquals(before,snapshot());
        assertEquals(409,c.send("POST","/api/events/2/registrations/cancel",body,null).status());
        assertEquals(before,snapshot());
    }
    Response cancel(Client c,String key)throws Exception{return c.send("POST","/api/events/1/registrations/cancel",JSON.writeValueAsString(Map.of("requestId",key,"expectedRound","1","expectedVersion","1")),null);}
    String state(long id){return jdbc.queryForObject("SELECT state FROM registration_current WHERE registration_id=?",String.class,id);}

    void cancellationPromotionRules(String mode)throws Exception{
        current(11,1,101,mode.equals("WAITLISTED")?"WAITLISTED":"EFFECTIVE",mode.equals("WAITLISTED")?2L:null);
        current(12,1,102,"WAITLISTED",9L);current(13,1,103,"WAITLISTED",3L);
        if(mode.equals("CLOSED"))jdbc.update("UPDATE club_event SET registration_closed=1 WHERE event_id=1");
        if(mode.equals("DISABLED"))jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=7");
        var r=cancel(client(101),"rules");assertEquals(200,r.status(),r.json().toString());
        boolean promotes=mode.equals("FIFO")||mode.equals("DISABLED");
        assertEquals(promotes?"PROMOTED":"WAITLISTED",state(13));assertEquals("WAITLISTED",state(12));
        assertEquals(promotes?1:0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='PROMOTE'",Integer.class));
        if(promotes){var h=jdbc.queryForMap("SELECT operator_user_id,executor_type,trigger_source FROM registration_history WHERE action='PROMOTE'");
            assertEquals(101L,((Number)h.get("operator_user_id")).longValue());assertEquals("SYSTEM",h.get("executor_type"));assertEquals("STUDENT_CANCEL",h.get("trigger_source"));}
    }
    void deadlineRejectsWithoutWrites()throws Exception{
        current(11,1,101,"EFFECTIVE",null);jdbc.update("UPDATE club_event SET deadline='2030-01-01 00:00:00.123' WHERE event_id=1");
        var c=client(101);var before=snapshot();var r=cancel(c,"deadline");assertEquals(409,r.status());assertEquals("DEADLINE_REACHED",r.json().get("code").asText());assertEquals(before,snapshot());
    }
    void actualReapplyAndOldReceiptNeverCancelNewRound()throws Exception{
        var c=client(101);
        var first=c.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","first","expectedState","ABSENT")),null);
        assertEquals(201,first.status(),first.json().toString());
        var registerRows=jdbc.queryForList("SELECT registration_id,user_id,event_id,HEX(request_id) AS request_key,success_round FROM registration_request");
        var oldHistory=jdbc.queryForList("SELECT * FROM registration_history ORDER BY history_id");
        assertEquals(200,cancel(c,"old-cancel").status());
        assertEquals(registerRows,jdbc.queryForList("SELECT registration_id,user_id,event_id,HEX(request_id) AS request_key,success_round FROM registration_request"));
        for(var old:oldHistory)assertEquals(old,jdbc.queryForMap("SELECT * FROM registration_history WHERE history_id=?",old.get("history_id")));
        var reapplied=c.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","reapply","expectedState","CANCELLED","expectedRound","1","expectedVersion","2")),null);
        assertEquals(201,reapplied.status(),reapplied.json().toString());
        var before=snapshot();var confirmed=cancel(c,"old-cancel");assertEquals(200,confirmed.status());
        assertEquals("1",data(confirmed).get("requestResult").get("round").asText());assertEquals("2",data(confirmed).get("current").get("round").asText());
        assertEquals(before,snapshot());assertEquals(200,c.get("/api/registrations/me").status());
        jdbc.update("UPDATE club_event SET deadline='2030-01-01 00:00:00' WHERE event_id=1");
        before=snapshot();assertEquals(200,cancel(c,"old-cancel").status());assertEquals(before,snapshot());
    }

    void injectedDatabaseFailuresRollbackEveryWrite(String stage)throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,1,102,"WAITLISTED",1L);
        var c=client(101);var before=snapshot();
        String table=stage.equals("CURRENT")?"registration_current":stage.equals("RECEIPT")?"registration_cancellation_request":"registration_history";
        String operation=stage.equals("CURRENT")?"UPDATE":"INSERT";
        String signal="SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected cancellation failure'";
        String statement=stage.equals("PROMOTE")?"BEGIN IF NEW.action='PROMOTE' THEN "+signal+"; END IF; END":signal;
        jdbc.execute("CREATE TRIGGER fail_cancel BEFORE "+operation+" ON "+table+" FOR EACH ROW "+statement);
        try{assertEquals(500,cancel(c,"rollback").status());assertEquals(before,snapshot());}
        finally{jdbc.execute("DROP TRIGGER fail_cancel");}
        assertEquals(200,cancel(c,"rollback").status());
    }
    void awaitDatabaseWaiters(int count)throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<end){
            int n=jdbc.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits",Integer.class);
            if(n>=count)return;
            Thread.sleep(25);
        }
        fail("未观察到实际InnoDB锁等待: "+count);
    }

    void realActivityLockWaitThenReceiptRecheck(String mode)throws Exception{
        current(11,1,101,"EFFECTIVE",null);var a=client(101);var b=client(101);
        var pool=Executors.newFixedThreadPool(2);
        try(var blocker=jdbc.getDataSource().getConnection()){
            blocker.setAutoCommit(false);
            try(var ps=blocker.prepareStatement("SELECT event_id FROM club_event WHERE event_id=1 FOR UPDATE")){ps.executeQuery().close();}
            var first=pool.submit(()->cancel(a,"shared"));
            awaitDatabaseWaiters(1);
            if(mode.equals("CROSS_DEADLINE")){
                testNow=Instant.parse("2030-01-02T00:00:00Z");blocker.commit();
                var r=first.get(10,TimeUnit.SECONDS);assertEquals(409,r.status());assertEquals("DEADLINE_REACHED",r.json().get("code").asText());
                assertEquals("EFFECTIVE",state(11));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));return;
            }
            String body=JSON.writeValueAsString(Map.of("requestId","shared","expectedRound","1","expectedVersion","1","reason",mode.equals("MISMATCH")?"different":""));
            var second=pool.submit(()->b.send("POST","/api/events/1/registrations/cancel",body,null));
            awaitDatabaseWaiters(2);assertFalse(first.isDone());assertFalse(second.isDone());blocker.commit();
            var r1=first.get(10,TimeUnit.SECONDS);var r2=second.get(10,TimeUnit.SECONDS);
            if(mode.equals("SAME")){
                assertEquals(200,r1.status());assertEquals(200,r2.status());
                assertEquals(Set.of("REGISTRATION_CANCELLED","CANCELLATION_CONFIRMED"),Set.of(r1.json().get("code").asText(),r2.json().get("code").asText()));
            }else{
                assertEquals(Set.of(200,409),Set.of(r1.status(),r2.status()));
                assertEquals("CANCEL_REQUEST_MISMATCH",(r1.status()==409?r1:r2).json().get("code").asText());
            }
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='STUDENT_CANCEL'",Integer.class));
        }finally{pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    void capacityExpansionStillPromotesBatchWithManagerSource()throws Exception{
        var a=client(101);var b=client(102);var c=client(103);
        jdbc.update("UPDATE club_event SET capacity=1 WHERE event_id=1");
        for(var student:List.of(a,b,c))assertEquals(201,student.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","join","expectedState","ABSENT")),null).status());
        var queue=jdbc.queryForList("SELECT * FROM registration_queue");var requests=jdbc.queryForList("SELECT registration_id,success_round FROM registration_request ORDER BY registration_id");
        var manager=client(202);String token=manager.get("/api/manager/events/1/capacity").json().get("event").get("editToken").asText();
        var response=manager.send("PATCH","/api/manager/events/1/capacity","{\"capacity\":4}",token);assertEquals(200,response.status(),response.json().toString());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='PROMOTED'",Integer.class));
        for(var h:jdbc.queryForList("SELECT operator_user_id,executor_type,trigger_source FROM registration_history WHERE action='PROMOTE'")){
            assertEquals(202L,((Number)h.get("operator_user_id")).longValue());assertEquals("SYSTEM",h.get("executor_type"));assertEquals("CAPACITY_INCREASE",h.get("trigger_source"));
        }
        assertEquals(queue,jdbc.queryForList("SELECT * FROM registration_queue"));assertEquals(requests,jdbc.queryForList("SELECT registration_id,success_round FROM registration_request ORDER BY registration_id"));
    }
    void strictBodyAndSecurityRejectWithoutWrites()throws Exception{
        current(11,1,101,"EFFECTIVE",null);var c=client(101);var before=snapshot();
        for(String body:List.of("{}","[]","null","{\"requestId\":\"x\",\"expectedRound\":1,\"expectedVersion\":\"1\"}","{\"requestId\":\"x\",\"expectedRound\":\"01\",\"expectedVersion\":\"1\"}","{\"requestId\":\"x\",\"expectedRound\":\"1\",\"expectedVersion\":\"1\",\"userId\":102}","{\"requestId\":\"x\",\"requestId\":\"y\",\"expectedRound\":\"1\",\"expectedVersion\":\"1\"}")){
            var r=c.send("POST","/api/events/1/registrations/cancel",body,null);assertEquals(400,r.status(),body);assertEquals(before,snapshot());
        }
        String token=c.csrf;c.csrf=null;assertEquals(403,cancel(c,"csrf").status());c.csrf=token;
        var anonymous=new Client();anonymous.csrf=anonymous.get("/api/auth/csrf").json().get("token").asText();assertEquals(401,cancel(anonymous,"anonymous").status());
        var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/events/1/registrations/cancel")).header("X-CSRF-TOKEN",c.csrf).header("Content-Type","text/plain").POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        var media=c.http.send(req,HttpResponse.BodyHandlers.ofString());assertEquals(415,media.statusCode());assertEquals(before,snapshot());
    }

    void postResponseContextRemainsBoundToCapturedPrincipal(String mode)throws Exception{
        current(11,1,101,"EFFECTIVE",null);var c=client(101);String original=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();
        probe="cancel";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();
        try{
            var future=pool.submit(()->cancel(c,"captured"));assertTrue(reached.await(10,TimeUnit.SECONDS));assertEquals(101,capturedOwner);assertEquals(original,capturedContext);
            c.login(mode.equals("SAME_ACCOUNT")?101:102);if(mode.equals("ABA"))c.login(101);
            String fresh=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();assertNotEquals(original,fresh);
            release.countDown();var response=future.get(10,TimeUnit.SECONDS);assertEquals(200,response.status());assertEquals(original,response.headers().firstValue("X-Auth-Context").orElseThrow());
            assertEquals(101L,jdbc.queryForObject("SELECT user_id FROM registration_cancellation_request",Long.class));assertEquals("CANCELLED",state(11));
        }finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }

    void committedReceiptWinsAfterRealWaitAcrossDeadline(String mode)throws Exception{
        current(11,1,101,"WAITLISTED",1L);var a=client(101);var b=client(101);
        connections.clear();probe="receipt";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{
            var first=pool.submit(()->cancel(a,"deadline-receipt"));assertTrue(reached.await(10,TimeUnit.SECONDS));
            assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));
            String body=JSON.writeValueAsString(Map.of("requestId","deadline-receipt","expectedRound","1","expectedVersion","1","reason",mode.equals("SAME")?"":"different"));
            var second=pool.submit(()->b.send("POST","/api/events/1/registrations/cancel",body,null));
            awaitDatabaseWaiters(1);assertFalse(second.isDone());testNow=Instant.parse("2030-01-02T00:00:00Z");release.countDown();
            assertEquals(200,first.get(10,TimeUnit.SECONDS).status());var r=second.get(10,TimeUnit.SECONDS);
            assertEquals(mode.equals("SAME")?200:409,r.status());assertEquals(mode.equals("SAME")?"CANCELLATION_CONFIRMED":"CANCEL_REQUEST_MISMATCH",r.json().get("code").asText());
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='STUDENT_CANCEL'",Integer.class));
            var before=snapshot();assertEquals(200,cancel(a,"deadline-receipt").status());assertEquals(before,snapshot());
        }finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    void damagedReceiptIsNeverTreatedAsANewIntent()throws Exception{
        current(11,1,101,"EFFECTIVE",null);var c=client(101);assertEquals(200,cancel(c,"integrity").status());
        jdbc.update("UPDATE registration_history SET operator_user_id=102 WHERE action='STUDENT_CANCEL'");
        var before=snapshot();assertEquals(500,cancel(c,"integrity").status());assertEquals(before,snapshot());assertEquals("CANCELLED",state(11));
    }
    void firstResponseProjectionFailureRollsBackCancellationAndPromotion()throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,1,102,"WAITLISTED",1L);var c=client(101);var before=snapshot();probe="projection";
        try{assertEquals(500,cancel(c,"projection").status());assertEquals(before,snapshot());}finally{probe="";}
        assertEquals(200,cancel(c,"projection").status());
    }

    void cancellationSerializesWithOtherRealHttpWriters(String operation)throws Exception{
        var owner=client(101);var follower=client(operation.equals("CAPACITY")?202:operation.equals("EVENT_CANCEL")?201:operation.equals("NEW")?103:101);
        assertEquals(201,owner.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","original","expectedState","ABSENT")),null).status());
        jdbc.update("UPDATE club_event SET capacity=1 WHERE event_id=1");
        var waiter=client(102);assertEquals(201,waiter.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","waiter","expectedState","ABSENT")),null).status());
        String token=operation.equals("CAPACITY")?follower.get("/api/manager/events/1/capacity").json().get("event").get("editToken").asText():operation.equals("EVENT_CANCEL")?follower.get("/api/admin/event-cancellations/1").json().get("cancellationToken").asText():null;
        connections.clear();probe="receipt";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{
            var first=pool.submit(()->cancel(owner,"competing"));assertTrue(reached.await(10,TimeUnit.SECONDS));
            var second=pool.submit(()->{
                if(operation.equals("CAPACITY"))return follower.send("PATCH","/api/manager/events/1/capacity","{\"capacity\":4}",token);
                if(operation.equals("EVENT_CANCEL"))return follower.send("POST","/api/admin/event-cancellations/1/cancel","{\"reason\":\"活动取消\"}",token);
                var body=operation.equals("NEW")?Map.of("requestId","new","expectedState","ABSENT"):Map.of("requestId","reapply","expectedState","CANCELLED","expectedRound","1","expectedVersion","2");
                return follower.send("POST","/api/events/1/registrations",JSON.writeValueAsString(body),null);
            });
            awaitDatabaseWaiters(1);assertFalse(second.isDone());release.countDown();assertEquals(200,first.get(10,TimeUnit.SECONDS).status());
            var other=second.get(10,TimeUnit.SECONDS);assertEquals(operation.equals("NEW")||operation.equals("REAPPLY")?201:200,other.status(),other.json().toString());
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='STUDENT_CANCEL'",Integer.class));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='PROMOTE'",Integer.class));
            if(operation.equals("NEW")||operation.equals("REAPPLY")){
                long user=operation.equals("NEW")?103:101;
                assertEquals("WAITLISTED",jdbc.queryForObject("SELECT state FROM registration_current WHERE user_id=?",String.class,user));
                assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state IN ('EFFECTIVE','PROMOTED')",Integer.class));
            }
            if(operation.equals("EVENT_CANCEL"))assertEquals("CANCELLED",jdbc.queryForObject("SELECT lifecycle FROM club_event WHERE event_id=1",String.class));
            var before=snapshot();assertEquals(200,cancel(owner,"competing").status());assertEquals(before,snapshot());
        }finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Autowired cn.edu.club.registration.application.StudentCancellationService cancellationService;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired org.springframework.context.ApplicationContext context;
    void existingWriteTransactionIsRejectedBeforeAnyCancellationWrite(){
        current(11,1,101,"EFFECTIVE",null);var before=snapshot();
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->tx.execute(status->cancellationService.cancel(101,1,new cn.edu.club.registration.application.StudentCancellationService.Command("outer",1,1,null))));
        assertEquals(before,snapshot());
    }
    void rebuiltServiceConfirmsPersistedReceiptWithActualReadOnlyRRSnapshot()throws Exception{
        current(11,1,101,"EFFECTIVE",null);var c=client(101);assertEquals(200,cancel(c,"rebuild").status());var before=snapshot();probe="rr-check";
        var rebuilt=new cn.edu.club.registration.application.StudentCancellationService(transactionManager,
            context.getBean(cn.edu.club.event.EventRegistrationAccess.class),
            context.getBean(cn.edu.club.registration.persistence.CancellationRepository.class),
            context.getBean(cn.edu.club.registration.persistence.JdbcRegistrationRepository.class),
            context.getBean(cn.edu.club.registration.persistence.RegistrationViewRepository.class),
            context.getBean(cn.edu.club.registration.persistence.CapacityPromotionRepository.class),jdbc,context.getBean(cn.edu.club.time.BusinessTime.class));
        try{assertEquals("CANCELLATION_CONFIRMED",rebuilt.cancel(101,1,new cn.edu.club.registration.application.StudentCancellationService.Command("rebuild",1,1,null)).code());assertTrue(rrConnection>0);assertEquals(before,snapshot());}finally{probe="";}
    }

    void reverseWritersHoldActualActivityLockBeforeStudentCancellation(String operation)throws Exception{
        current(11,1,101,"EFFECTIVE",null);var owner=client(101);var other=client(operation.equals("NEW")?102:201);
        String token=operation.equals("EVENT_CANCEL")?other.get("/api/admin/event-cancellations/1").json().get("cancellationToken").asText():null;
        probe=operation.equals("NEW")?"new-first":"event-first";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{
            var first=pool.submit(()->operation.equals("NEW")?other.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","new-first","expectedState","ABSENT")),null):other.send("POST","/api/admin/event-cancellations/1/cancel","{\"reason\":\"关闭活动\"}",token));
            assertTrue(reached.await(10,TimeUnit.SECONDS));var second=pool.submit(()->cancel(owner,"reverse"));awaitDatabaseWaiters(1);assertFalse(second.isDone());release.countDown();
            var r1=first.get(10,TimeUnit.SECONDS);assertEquals(operation.equals("NEW")?201:200,r1.status(),r1.json().toString());var r2=second.get(10,TimeUnit.SECONDS);
            assertEquals(operation.equals("NEW")?200:409,r2.status());if(operation.equals("EVENT_CANCEL")){assertEquals("EVENT_CANCELLED",r2.json().get("code").asText());assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));}
            else{assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));assertEquals("CANCELLED",state(11));}
        }finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    void completeCancellationQueryHistoryAndPublicCountsIntegration()throws Exception{
        var a=client(101);var b=client(102);jdbc.update("UPDATE club_event SET capacity=1 WHERE event_id IN (1,2)");
        for(var student:List.of(a,b))assertEquals(201,student.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","linked-first","expectedState","ABSENT")),null).status());
        String aId=data(a.get("/api/events/1/registrations/me")).get("registrationId").asText();
        String bId=data(b.get("/api/events/1/registrations/me")).get("registrationId").asText();
        assertEquals(200,cancel(a,"linked-cancel").status());
        assertEquals("CANCELLED",data(a.get("/api/registrations/me")).get("items").get(0).get("participationState").asText());
        assertEquals("STUDENT_CANCEL",data(a.get("/api/registrations/me/"+aId)).get("history").get("items").get(0).get("action").asText());
        assertEquals("PROMOTED",data(b.get("/api/registrations/me")).get("items").get(0).get("participationState").asText());
        assertEquals("PROMOTE",data(b.get("/api/registrations/me/"+bId)).get("history").get("items").get(0).get("action").asText());
        var publicOne=a.get("/api/student/events/1");assertEquals(200,publicOne.status());assertEquals(1,publicOne.json().get("occupiedCount").asInt());assertEquals(0,publicOne.json().get("remainingCapacity").asInt());
        assertEquals(201,a.send("POST","/api/events/2/registrations",JSON.writeValueAsString(Map.of("requestId","solo-first","expectedState","ABSENT")),null).status());
        String solo=data(a.get("/api/events/2/registrations/me")).get("registrationId").asText();
        var before=a.get("/api/student/events/2").json();assertEquals(1,before.get("occupiedCount").asInt());assertEquals(0,before.get("remainingCapacity").asInt());
        assertEquals(200,a.send("POST","/api/events/2/registrations/cancel",JSON.writeValueAsString(Map.of("requestId","solo-cancel","expectedRound","1","expectedVersion","1")),null).status());
        var after=a.get("/api/student/events/2").json();assertEquals(0,after.get("occupiedCount").asInt());assertEquals(1,after.get("remainingCapacity").asInt());
        assertEquals("STUDENT_CANCEL",data(a.get("/api/registrations/me/"+solo)).get("history").get("items").get(0).get("action").asText());
        assertEquals(201,a.send("POST","/api/events/2/registrations",JSON.writeValueAsString(Map.of("requestId","solo-reapply","expectedState","CANCELLED","expectedRound","1","expectedVersion","2")),null).status());
        var latest=data(a.get("/api/registrations/me/"+solo));assertEquals("2",latest.get("current").get("round").asText());assertEquals("REAPPLY",latest.get("history").get("items").get(0).get("action").asText());
        assertEquals(2,data(a.get("/api/registrations/me")).get("totalElements").asInt());
        var restored=a.get("/api/student/events/2").json();assertEquals(1,restored.get("occupiedCount").asInt());assertEquals(0,restored.get("remainingCapacity").asInt());
    }

 @ParameterizedTest @ValueSource(strings={"EXPAND","SHRINK"})
 void ac3ThreeWriters(String group)throws Exception{
  var proof=new LinkedHashMap<String,Object>();proof.put("baseline",System.getenv("AC3_BASELINE"));proof.put("group",group);
  for(int id:List.of(104,105,106))jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,'STUDENT')",id,"s32"+id,HASH);
  var owner=client(101);var manager=client(202);var newcomer=client(106);
  for(int id:List.of(101,102,103,104,105)){var c=client(id);assertEquals(201,c.send("POST","/api/events/1/registrations",JSON.writeValueAsString(Map.of("requestId","setup-"+id,"expectedState","ABSENT")),null).status());}
  String token=manager.get("/api/manager/events/1/capacity").json().get("event").get("editToken").asText();assertEquals(200,manager.send("PATCH","/api/manager/events/1/capacity","{\"capacity\":4}",token).status());
  // Explicit capacity-only fixture creates legal shrink headroom; participation is real HTTP/production promotion.
  jdbc.update("UPDATE club_event SET capacity=5 WHERE event_id=1");
  int target=group.equals("SHRINK")?3:6;token=manager.get("/api/manager/events/1/capacity").json().get("event").get("editToken").asText();final String capToken=token;
  var before=snapshot();proof.put("before",before);proof.put("fixtureNote","capacity alone set to 5 after real HTTP enrollment and manager FIFO promotion; no participation state written by SQL");proof.put("identities",Map.of("cancel",101,"manager",202,"new",106));proof.put("requests",Map.of("capacity",target,"cancel",Map.of("requestId","ac3-cancel","expectedRound","1","expectedVersion","1"),"new",Map.of("requestId","ac3-new","expectedState","ABSENT")));
  var oldRequests=jdbc.queryForList("SELECT user_id,event_id,action,HEX(request_id) request_hex,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id");
  connections.clear();probe="receipt";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(3);
  try{
   var c=pool.submit(()->cancel(owner,"ac3-cancel"));assertTrue(reached.await(10,TimeUnit.SECONDS));
   var cap=pool.submit(()->manager.send("PATCH","/api/manager/events/1/capacity","{\"capacity\":"+target+"}",capToken));
   var n=pool.submit(()->newcomer.send("POST","/api/events/1/registrations","{\"requestId\":\"ac3-new\",\"expectedState\":\"ABSENT\"}",null));
   List<Map<String,Object>> locks=List.of();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
   while(System.nanoTime()<end){locks=jdbc.queryForList("SELECT rt.PROCESSLIST_ID waiting_connection,bt.PROCESSLIST_ID blocking_connection,r.OBJECT_SCHEMA,r.OBJECT_NAME,r.INDEX_NAME,r.LOCK_DATA,r.LOCK_STATUS,h.LOCK_STATUS held_status FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks r ON r.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID AND r.ENGINE=w.ENGINE JOIN performance_schema.data_locks h ON h.ENGINE_LOCK_ID=w.BLOCKING_ENGINE_LOCK_ID AND h.ENGINE=w.ENGINE JOIN performance_schema.threads rt ON rt.THREAD_ID=w.REQUESTING_THREAD_ID JOIN performance_schema.threads bt ON bt.THREAD_ID=w.BLOCKING_THREAD_ID WHERE r.OBJECT_SCHEMA=DATABASE() AND r.OBJECT_NAME='club_event' AND h.OBJECT_NAME='club_event' AND r.INDEX_NAME='PRIMARY' AND h.INDEX_NAME='PRIMARY' AND r.LOCK_DATA='1' AND h.LOCK_DATA='1' AND r.LOCK_STATUS='WAITING' AND h.LOCK_STATUS='GRANTED'");if(locks.size()>=2)break;Thread.sleep(20);}
   proof.put("locks",locks);proof.put("requestConnections",new LinkedHashMap<>(connections)); for(String key:List.of("PATCH /api/manager/events/1/capacity","POST /api/events/1/registrations")){assertTrue(connections.containsKey(key));assertTrue(locks.stream().anyMatch(row->((Number)row.get("waiting_connection")).longValue()==connections.get(key)));}assertTrue(locks.size()>=2);assertFalse(cap.isDone());assertFalse(n.isDone());release.countDown();
   var cr=c.get(15,TimeUnit.SECONDS);var ar=cap.get(15,TimeUnit.SECONDS);var nr=n.get(15,TimeUnit.SECONDS);proof.put("responses",Map.of("cancel",cr.json(),"capacity",ar.json(),"new",nr.json()));proof.put("statuses",Map.of("cancel",cr.status(),"capacity",ar.status(),"new",nr.status()));assertEquals(200,cr.status());if(ar.status()==400){assertEquals("INVALID_CAPACITY_INPUT",ar.json().get("code").asText());assertTrue(target<capacityLockedOccupied);assertTrue(capacityLockedOccupied>=4);assertEquals(3,target);assertTrue(ar.json().get("message").asText().contains("："+capacityLockedOccupied));}else if(ar.status()==409){assertEquals("EVENT_CAPACITY_CONFLICT",ar.json().get("code").asText());}else{assertEquals(200,ar.status());assertEquals("EXPAND",group);}proof.put("capacityLockedOccupied",capacityLockedOccupied);proof.put("capacityLockedBefore",capacityLockedSnapshot);assertEquals(201,nr.status());
   long occupied=jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state IN ('EFFECTIVE','PROMOTED') AND event_id=1",Long.class);assertTrue(occupied<=jdbc.queryForObject("SELECT capacity FROM club_event WHERE event_id=1",Integer.class));assertEquals("CANCELLED",jdbc.queryForObject("SELECT state FROM registration_current WHERE user_id=101",String.class));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_cancellation_request",Integer.class));
   var current=jdbc.queryForList("SELECT * FROM registration_current ORDER BY registration_id");
   for(var row:current){long id=((Number)row.get("registration_id")).longValue();long v=((Number)row.get("version_no")).longValue();assertEquals(v,jdbc.queryForObject("SELECT MAX(version_after) FROM registration_history WHERE registration_id=?",Long.class,id));assertEquals(v,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE registration_id=?",Long.class,id));}
   for(var old:oldRequests){var now=jdbc.queryForMap("SELECT user_id,event_id,action,HEX(request_id) request_hex,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request WHERE user_id=?",old.get("user_id"));assertEquals(old,now);}
   assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE user_id=106 AND event_id=1",Integer.class));
   var ordered=jdbc.queryForList("SELECT state,wait_seq FROM registration_current WHERE wait_seq IS NOT NULL ORDER BY wait_seq");boolean waiting=false;for(var row:ordered){if(row.get("state").equals("WAITLISTED"))waiting=true;if(row.get("state").equals("PROMOTED"))assertFalse(waiting);}
   long queue=jdbc.queryForObject("SELECT last_seq FROM registration_queue WHERE event_id=1",Long.class);long max=jdbc.queryForObject("SELECT MAX(wait_seq) FROM registration_current WHERE event_id=1",Long.class);assertEquals(max,queue);
   assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history WHERE action='STUDENT_CANCEL'",Integer.class));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE user_id=106",Integer.class));assertEquals(6,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current",Integer.class));var receipt=jdbc.queryForMap("SELECT * FROM registration_cancellation_request");assertEquals(101L,((Number)receipt.get("user_id")).longValue());assertEquals(1L,((Number)receipt.get("expected_round")).longValue());assertEquals(1L,((Number)receipt.get("expected_version")).longValue());assertEquals(2L,((Number)receipt.get("cancelled_version")).longValue());proof.put("after",snapshot());proof.put("serialExplanation","cancel holds activity lock first; remaining order derived from new state and history keys, all requests returned only after commit");proof.put("execution","PASS");
  }catch(Throwable failure){proof.put("execution","FAIL");proof.put("failureType",failure.getClass().getName());proof.put("after",snapshot());throw failure;}
  finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));Files.createDirectories(Path.of("target/ac3-evidence"));JSON.findAndRegisterModules().writeValue(Path.of("target/ac3-evidence/"+group+".json").toFile(),proof);}
 }
}
