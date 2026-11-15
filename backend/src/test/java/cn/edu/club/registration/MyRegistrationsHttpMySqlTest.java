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
@Import(MyRegistrationsHttpMySqlTest.Probes.class)
@DirtiesContext
@EnabledIfEnvironmentVariable(named="MY_REGISTRATIONS_HTTP_MYSQL_TEST",matches="true")
class MyRegistrationsHttpMySqlTest {
    static final ObjectMapper JSON=new ObjectMapper();
    static final String PASSWORD=UUID.randomUUID().toString();
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(PASSWORD);
    static volatile String probe="";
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
        String url=System.getenv("MY_REGISTRATIONS_HTTP_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_my_registrations_http_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("只允许随机新隔离库");
        p.add("spring.datasource.url",()->url);p.add("spring.datasource.username",()->System.getenv("MY_REGISTRATIONS_HTTP_TEST_USER"));p.add("spring.datasource.password",()->System.getenv("MY_REGISTRATIONS_HTTP_TEST_PASSWORD"));
    }
    @TestConfiguration static class Probes {
        @Bean @Primary Clock clock(){return Clock.fixed(Instant.parse("2030-01-01T00:00:00.123Z"),ZoneOffset.UTC);}
        @Bean WebMvcConfigurer captureMe(){return new WebMvcConfigurer(){@Override public void addInterceptors(InterceptorRegistry registry){registry.addInterceptor(new HandlerInterceptor(){@Override public boolean preHandle(HttpServletRequest r,HttpServletResponse s,Object handler){if(r.getServletPath().equals("/api/auth/me"))lastSeenSession=r.getSession(false);if("GET".equals(r.getMethod())&&r.getServletPath().equals("/api/auth/me")&&probe.equals("me")&&meClaimed.compareAndSet(false,true)){capturePrincipal();pause();}return true;}});}};}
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
    @BeforeEach void reset(){
        probe="";release.countDown();observedRR.set(false);meClaimed.set(false);capturedOwner=0;capturedContext=null;lastSeenSession=null;
        for(String t:List.of("registration_request","registration_history","registration_current","registration_queue","event_cancellation_history","event_review_history","club_event","club_organizer","club","app_user"))jdbc.update("DELETE FROM "+t);
        for(int id:List.of(101,102,103))jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,'STUDENT')",id,"s32"+id,HASH);
        for(int id:List.of(201,202))jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,?)",id,"s32"+id,HASH,id==201?"ADMIN":"CLUB_MANAGER");
        jdbc.update("INSERT INTO club(club_id,name) VALUES (7,'查询社团'),(8,'另一社团')");
        jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (202,7)");
        for(int id=1;id<=6;id++)event(id,id==6?8:7);
        assertEquals(List.of("1","2","3","4","5","6","7","8","9"),jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success=true AND version IS NOT NULL ORDER BY installed_rank",String.class));
    }
    void event(long id,long club){jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,title,content,location,starts_at,deadline,capacity,created_at) VALUES (?,?,'PUBLISHED',?,'内容','教室','2030-01-03','2030-01-02',2,'2029-12-01')",id,club,"活动"+id);}
    void current(long id,long event,long user,String state,Long seq){jdbc.update("INSERT INTO registration_current(registration_id,event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,?,1,1,?,'2030-01-01 00:00:00.123',?)",id,event,user,state,seq);}
    void history(long id,long round,long version,String action,String from,String to,String reason){jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,reason) VALUES (?,?,?,?,?,?,'2030-01-01 00:00:00.123',101,?)",id,round,version,action,from,to,reason);}
    record Response(int status,JsonNode json,HttpHeaders headers){}
    class Client {
        final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();String csrf;
        Response send(String method,String path,String body,String ifMatch)throws Exception{
            var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(20));
            if(csrf!=null)b.header("X-CSRF-TOKEN",csrf);if(body!=null)b.header("Content-Type","application/json");if(ifMatch!=null)b.header("If-Match",ifMatch);
            var r=http.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if(path.startsWith("/api/registrations/me")||path.equals("/api/auth/me"))assertTrue(r.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
            return new Response(r.statusCode(),r.body().isEmpty()?null:JSON.readTree(r.body()),r.headers());
        }
        Response get(String p)throws Exception{return send("GET",p,null,null);}
        void login(int id)throws Exception{csrf=get("/api/auth/csrf").json().get("token").asText();assertEquals(200,send("POST","/api/auth/login",JSON.writeValueAsString(Map.of("username","s32"+id,"password",PASSWORD)),null).status());csrf=get("/api/auth/csrf").json().get("token").asText();assertEquals(""+id,get("/api/auth/me").json().get("userId").asText());}
    }
    Client client(int id)throws Exception{var c=new Client();c.login(id);return c;}
    JsonNode data(Response r){assertEquals(200,r.status(),()->String.valueOf(r.json()));return r.json().get("data");}
    List<Map<String,Object>> snapshot(){var all=new ArrayList<Map<String,Object>>();for(String t:List.of("registration_current","registration_history","registration_request","registration_queue","club_event","event_cancellation_history","event_review_history"))for(var row:jdbc.queryForList("SELECT * FROM "+t+" ORDER BY 1,2")){var copy=new LinkedHashMap<String,Object>();copy.put("table",t);row.forEach((k,v)->copy.put(k,v instanceof byte[] bytes?HexFormat.of().formatHex(bytes):v));all.add(copy);}return all;}
    static Set<String> fields(JsonNode n){var names=new HashSet<String>();n.fieldNames().forEachRemaining(names::add);return names;}
    @Test void ownListStablePagesFiltersAndCurrentWhiteList()throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,2,101,"WAITLISTED",5L);current(13,3,101,"PROMOTED",9L);current(14,4,101,"CANCELLED",null);current(15,5,101,"EVENT_INVALIDATED",null);current(16,6,102,"EFFECTIVE",null);
        var c=client(101);var before=snapshot();var r=c.get("/api/registrations/me?size=2");assertEquals("REGISTRATION_LIST",r.json().get("code").asText());var d=data(r);assertEquals(5,d.get("totalElements").asInt());assertEquals(3,d.get("totalPages").asInt());assertEquals("15",d.get("items").get(0).get("registrationId").asText());assertEquals("14",d.get("items").get(1).get("registrationId").asText());
        assertEquals(Set.of("registrationId","eventId","eventTitle","clubName","startsAt","deadline","eventLifecycle","registrationClosed","round","version","participationState","registeredAt","waitlistPosition","publicCancellationReason"),fields(d.get("items").get(0)));
        assertEquals("2030-01-01T00:00:00.123Z",d.get("items").get(0).get("registeredAt").asText());
        assertEquals("13",data(c.get("/api/registrations/me?size=2&page=1")).get("items").get(0).get("registrationId").asText());
        var empty=data(c.get("/api/registrations/me?page=9&size=2"));assertTrue(empty.get("items").isEmpty());assertEquals(5,empty.get("totalElements").asInt());
        for(String state:List.of("EFFECTIVE","WAITLISTED","PROMOTED","CANCELLED","EVENT_INVALIDATED")){var rows=data(c.get("/api/registrations/me?participationState="+state));assertEquals(1,rows.get("totalElements").asInt());assertEquals(state,rows.get("items").get(0).get("participationState").asText());}
        assertEquals(before,snapshot());assertTrue(observedRR.get());
        // 重报可更新时间而保留较小ID；主排序必须优先时间，不能仅靠ID。
        jdbc.update("UPDATE registration_current SET registered_at='2030-01-01 00:00:01.123' WHERE registration_id=11");
        var sorted=data(c.get("/api/registrations/me?size=2"));assertEquals("11",sorted.get("items").get(0).get("registrationId").asText());assertEquals("15",sorted.get("items").get(1).get("registrationId").asText());assertEquals("14",data(c.get("/api/registrations/me?size=2&page=1")).get("items").get(0).get("registrationId").asText());
    }
    @Test void latestRoundSeparateFromHistoryAndReasonWhitelist()throws Exception{
        current(11,1,101,"PROMOTED",5L);jdbc.update("UPDATE registration_current SET round_no=3,version_no=6 WHERE registration_id=11");
        history(11,1,1,"REGISTER",null,"EFFECTIVE","内部首次说明");history(11,1,2,"STUDENT_CANCEL","EFFECTIVE","CANCELLED","本人原因");history(11,3,5,"REAPPLY","CANCELLED","WAITLISTED","内部重报说明");history(11,3,6,"PROMOTE","WAITLISTED","PROMOTED","内部转正说明");history(11,2,3,"REAPPLY","CANCELLED","EFFECTIVE","内部说明");history(11,2,4,"STUDENT_CANCEL","EFFECTIVE","CANCELLED","本人原因");
        var c=client(101);var before=snapshot();var d=data(c.get("/api/registrations/me/11?historySize=2"));assertEquals("3",d.get("current").get("round").asText());assertEquals("6",d.get("current").get("version").asText());assertEquals("PROMOTE",d.get("history").get("items").get(0).get("action").asText());assertEquals(6,d.get("history").get("totalElements").asInt());
        assertEquals(Set.of("current","activity","history"),fields(d));assertEquals(Set.of("eventTitle","clubName","location","startsAt","deadline","eventLifecycle","registrationClosed","publicCancellationReason"),fields(d.get("activity")));
        var full=data(c.get("/api/registrations/me/11"));for(var h:full.get("history").get("items")){assertEquals(Set.of("historyId","round","versionAfter","action","fromState","toState","occurredAt","activityCancellationReason","ownCancellationReason"),fields(h));String action=h.get("action").asText();assertEquals(action.equals("EVENT_CANCEL")?"历史公开原因":null,h.get("activityCancellationReason").isNull()?null:h.get("activityCancellationReason").asText());assertEquals(action.equals("STUDENT_CANCEL")?"本人原因":null,h.get("ownCancellationReason").isNull()?null:h.get("ownCancellationReason").asText());}
        assertFalse(full.toString().contains("内部"));assertTrue(data(c.get("/api/registrations/me/11?historyPage=99")).get("history").get("items").isEmpty());assertEquals(before,snapshot());
    }
    @Test void emptyOwnListAndLegacyMissingHistoryRemainReadable()throws Exception{
        var c=client(101);assertTrue(data(c.get("/api/registrations/me")).get("items").isEmpty());current(11,1,101,"EFFECTIVE",null);assertTrue(data(c.get("/api/registrations/me/11")).get("history").get("items").isEmpty());
    }
    @Test void rejectsUnknownDuplicateInvalidParametersAndGetBodiesWithoutWrite()throws Exception{
        current(11,1,101,"EFFECTIVE",null);var c=client(101);var before=snapshot();
        for(String q:List.of("userId=102","studentId=102","role=ADMIN","sort=id","page=-1","page=01","page=","page=2147483648","page=2147483647&size=50","size=0","size=51","size=1.5","page=0&page=0","participationState=","participationState=REGISTER","participationState=EFFECTIVE&participationState=WAITLISTED")){var r=c.get("/api/registrations/me?"+q);assertEquals(400,r.status(),q);assertEquals("INVALID_REGISTRATION_QUERY",r.json().get("code").asText());assertTrue(r.json().get("data").isNull());}
        for(String q:List.of("page=0","userId=102","historyPage=-1","historySize=0","historySize=51","historySize=2&historySize=2","historyPage=2147483647&historySize=50"))assertEquals(400,c.get("/api/registrations/me/11?"+q).status(),q);
        for(String path:List.of("/api/registrations/me","/api/registrations/me/11"))assertEquals(400,c.send("GET",path,"{}",null).status());assertEquals(before,snapshot());
    }
    @Test void sessionRoleOwnerAndInvalidIdsAreIsolated()throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,2,102,"EFFECTIVE",null);var c=client(101);var before=snapshot();
        JsonNode canonical=null;for(String id:List.of("12","999","0","-1","01","abc","9223372036854775808")){var r=c.get("/api/registrations/me/"+id);assertEquals(404,r.status(),id);assertEquals("RESOURCE_NOT_FOUND",r.json().get("code").asText());if(canonical==null)canonical=r.json();else assertEquals(canonical,r.json());}
        for(String path:List.of("/api/registrations/me","/api/registrations/me/11")){assertEquals(401,new Client().get(path).status());assertEquals(403,client(202).get(path).status());assertEquals(403,client(201).get(path).status());}
        assertEquals("12",data(client(102).get("/api/registrations/me")).get("items").get(0).get("registrationId").asText());assertEquals(before,snapshot());
    }
    @Test void dynamicPositionRefreshesAfterRealCapacityPromotion()throws Exception{
        current(11,1,102,"EFFECTIVE",null);current(12,1,103,"WAITLISTED",2L);current(13,1,101,"WAITLISTED",9L);jdbc.update("UPDATE club_event SET capacity=1 WHERE event_id=1");jdbc.update("INSERT INTO registration_queue(event_id,last_seq) VALUES (1,9)");
        var c=client(101);assertEquals(2,data(c.get("/api/registrations/me/13")).get("current").get("waitlistPosition").asInt());
        var manager=client(202);var token=manager.get("/api/manager/events/1/capacity").json().get("event").get("editToken").asText();assertEquals(200,manager.send("PATCH","/api/manager/events/1/capacity","{\"capacity\":2}",token).status());
        var before=snapshot();assertEquals(1,data(c.get("/api/registrations/me")).get("items").get(0).get("waitlistPosition").asInt());assertEquals(1,data(c.get("/api/registrations/me/13")).get("current").get("waitlistPosition").asInt());assertEquals(before,snapshot());
        var promoted=data(client(103).get("/api/registrations/me/12")).get("current");assertEquals("PROMOTED",promoted.get("participationState").asText());assertTrue(promoted.get("waitlistPosition").isNull());
    }
    @Test void realAdminCancellationPrivateCauseAndStudentCancelledHistoryPreserved()throws Exception{
        current(11,1,101,"WAITLISTED",5L);current(12,1,102,"CANCELLED",2L);history(12,1,2,"STUDENT_CANCEL","WAITLISTED","CANCELLED","学生原原因");var admin=client(201);String token=admin.get("/api/admin/event-cancellations/1").json().get("cancellationToken").asText();assertEquals(200,admin.send("POST","/api/admin/event-cancellations/1/cancel","{\"reason\":\"天气原因公开\"}",token).status());
        var c=client(101);var before=snapshot();var d=data(c.get("/api/registrations/me/11"));assertEquals("EVENT_INVALIDATED",d.get("current").get("participationState").asText());assertTrue(d.get("current").get("waitlistPosition").isNull());assertEquals("天气原因公开",d.get("activity").get("publicCancellationReason").asText());assertEquals("天气原因公开",d.get("history").get("items").get(0).get("activityCancellationReason").asText());assertEquals(404,c.get("/api/student/events/1").status());
        var studentCancelled=data(client(102).get("/api/registrations/me/12"));assertEquals("CANCELLED",studentCancelled.get("current").get("participationState").asText());assertEquals("学生原原因",studentCancelled.get("history").get("items").get(0).get("ownCancellationReason").asText());assertEquals("天气原因公开",studentCancelled.get("activity").get("publicCancellationReason").asText());assertEquals(before,snapshot());
    }
    @Test void closeDeadlineAndDisabledClubDoNotGateOwnReads()throws Exception{
        current(11,1,101,"WAITLISTED",7L);var c=client(101);jdbc.update("UPDATE club_event SET registration_closed=true,deadline='2029-01-01' WHERE event_id=1");jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=7");var before=snapshot();assertEquals(1,data(c.get("/api/registrations/me")).get("items").size());assertEquals(1,data(c.get("/api/registrations/me/11")).get("current").get("waitlistPosition").asInt());assertEquals(before,snapshot());
    }
    @Test void repeatableReadListCountAndItemsIgnoreConcurrentCommit()throws Exception{
        current(11,1,101,"EFFECTIVE",null);var c=client(101);probe="list";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();try{var future=pool.submit(()->c.get("/api/registrations/me"));assertTrue(reached.await(10,TimeUnit.SECONDS));current(12,2,101,"EFFECTIVE",null);release.countDown();var d=data(future.get(10,TimeUnit.SECONDS));assertEquals(1,d.get("totalElements").asInt());assertEquals(1,d.get("items").size());probe="";assertEquals(2,data(c.get("/api/registrations/me")).get("totalElements").asInt());assertTrue(observedRR.get());}finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void repeatableReadDetailCurrentAndHistoryIgnoreConcurrentCommit()throws Exception{
        current(11,1,101,"EFFECTIVE",null);history(11,1,1,"REGISTER",null,"EFFECTIVE",null);var c=client(101);probe="detail";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();try{var future=pool.submit(()->c.get("/api/registrations/me/11"));assertTrue(reached.await(10,TimeUnit.SECONDS));jdbc.execute((ConnectionCallback<Void>)conn->{conn.setAutoCommit(false);try(var s=conn.createStatement()){s.executeUpdate("UPDATE registration_current SET state='CANCELLED',version_no=2 WHERE registration_id=11");s.executeUpdate("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,reason) VALUES (11,1,2,'STUDENT_CANCEL','EFFECTIVE','CANCELLED','2030-01-01',101,'本人')");conn.commit();}finally{conn.setAutoCommit(true);}return null;});release.countDown();var d=data(future.get(10,TimeUnit.SECONDS));assertEquals("1",d.get("current").get("version").asText());assertEquals(1,d.get("history").get("totalElements").asInt());assertEquals(1,d.get("history").get("items").size());probe="";assertEquals("2",data(c.get("/api/registrations/me/11")).get("current").get("version").asText());}finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }
    @Test void realExplainForListFilterCountQueueAndHistory()throws Exception{
        var batch=new ArrayList<Object[]>();for(int i=1000;i<3000;i++)batch.add(new Object[]{i,7,"活动"+i});jdbc.batchUpdate("INSERT INTO club_event(event_id,club_id,lifecycle,title,content,location,starts_at,deadline,capacity,created_at) VALUES (?,?,'PUBLISHED',?,'内容','教室','2030-01-03','2030-01-02',2,'2029-12-01')",batch);
        batch.clear();for(int i=1000;i<3000;i++)batch.add(new Object[]{i,i%10==0?101:102});jdbc.batchUpdate("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at) VALUES (?,?,1,1,'EFFECTIVE','2030-01-01')",batch);
        long ownedId=jdbc.queryForObject("SELECT registration_id FROM registration_current WHERE user_id=101 ORDER BY registration_id LIMIT 1",Long.class);
        history(ownedId,1,1,"REGISTER",null,"EFFECTIVE",null);
        jdbc.execute("ANALYZE TABLE registration_current,registration_history,club_event,club");
        String select=(String)org.springframework.test.util.ReflectionTestUtils.getField(MyRegistrationsRepository.class,"SELECT");String from=(String)org.springframework.test.util.ReflectionTestUtils.getField(MyRegistrationsRepository.class,"FROM");String state=(String)org.springframework.test.util.ReflectionTestUtils.getField(MyRegistrationsRepository.class,"STATE");
        var plans=new LinkedHashMap<String,Object>();plans.put("fixtureRows",2000);plans.put("ownRows",200);plans.put("list",jdbc.queryForList("EXPLAIN "+select+from+"WHERE c.user_id=101 ORDER BY c.registered_at DESC,c.registration_id DESC LIMIT 20"));plans.put("filteredList",jdbc.queryForList("EXPLAIN "+select+from+"WHERE c.user_id=101 AND "+state+"='EFFECTIVE' ORDER BY c.registered_at DESC,c.registration_id DESC LIMIT 20"));plans.put("count",jdbc.queryForList("EXPLAIN SELECT COUNT(*)"+from+"WHERE c.user_id=101"));plans.put("history",jdbc.queryForList("EXPLAIN SELECT h.history_id FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id WHERE c.user_id=101 AND c.registration_id="+ownedId+" ORDER BY h.round_no DESC,h.history_id DESC LIMIT 20"));
        plans.put("listActual",jdbc.queryForList("EXPLAIN ANALYZE "+select+from+"WHERE c.user_id=101 ORDER BY c.registered_at DESC,c.registration_id DESC LIMIT 20"));
        plans.put("historyActual",jdbc.queryForList("EXPLAIN ANALYZE SELECT h.history_id FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id WHERE c.user_id=101 AND c.registration_id="+ownedId+" ORDER BY h.round_no DESC,h.history_id DESC LIMIT 20"));
        Files.createDirectories(Path.of("target"));JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/story32-query-plans.json").toFile(),plans);
        assertEquals(200,data(client(101).get("/api/registrations/me")).get("totalElements").asInt());assertFalse(((List<?>)plans.get("list")).isEmpty());
    }
    @Test void existingSingleEventQueryAndFirstRegistrationStillWork()throws Exception{
        var c=client(101);assertTrue(data(c.get("/api/events/1/registrations/me")).isNull());assertEquals(201,c.send("POST","/api/events/1/registrations","{\"requestId\":\"s32-existing\",\"expectedState\":\"ABSENT\"}",null).status());var before=snapshot();var own=data(c.get("/api/events/1/registrations/me"));var list=data(c.get("/api/registrations/me")).get("items").get(0);assertEquals(own.get("registrationId"),list.get("registrationId"));assertEquals(own.get("participationState"),list.get("participationState"));assertEquals(before,snapshot());
    }
    static String authContext(Response r){String value=r.headers().firstValue("X-Auth-Context").orElse(null);assertNotNull(value);assertTrue(value.matches("[A-Za-z0-9_-]{43}"));return value;}
    @Test void authContextIsStableAndBoundToEachActualStudentAcrossThreeReads()throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,2,102,"CANCELLED",null);
        for(int user:List.of(101,102)){var c=client(user);var me=c.get("/api/auth/me");assertEquals(""+user,me.json().get("userId").asText());String marker=authContext(me);assertEquals(marker,authContext(c.get("/api/auth/me")));var list=c.get("/api/registrations/me");assertEquals(marker,authContext(list));String id=user==101?"11":"12";assertEquals(id,data(list).get("items").get(0).get("registrationId").asText());var detail=c.get("/api/registrations/me/"+id);assertEquals(id,data(detail).get("current").get("registrationId").asText());assertEquals(marker,authContext(detail));assertFalse(detail.json().toString().contains(marker));}
    }
    @Test void sameBrowserAtoBtoAGetsDistinctContextsAndOwnerResults()throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,2,102,"CANCELLED",null);var c=client(101);String a1=authContext(c.get("/api/auth/me"));c.login(102);String b=authContext(c.get("/api/auth/me"));assertEquals("12",data(c.get("/api/registrations/me")).get("items").get(0).get("registrationId").asText());c.login(101);String a2=authContext(c.get("/api/auth/me"));assertEquals(3,Set.of(a1,b,a2).size());assertEquals("11",data(c.get("/api/registrations/me")).get("items").get(0).get("registrationId").asText());
    }
    @Test void sameAccountReloginChangesContextAndRetainsSessionCsrfRules()throws Exception{
        var c=client(101);String old=authContext(c.get("/api/auth/me")),oldCsrf=c.csrf;c.login(101);String fresh=authContext(c.get("/api/auth/me"));assertNotEquals(old,fresh);String freshCsrf=c.csrf;assertNotEquals(oldCsrf,freshCsrf);c.csrf=oldCsrf;var before=snapshot();assertEquals(403,c.send("POST","/api/events/1/registrations","{\"requestId\":\"old-token\",\"expectedState\":\"ABSENT\"}",null).status());assertEquals(before,snapshot());c.csrf=freshCsrf;assertEquals(201,c.send("POST","/api/events/1/registrations","{\"requestId\":\"fresh-token\",\"expectedState\":\"ABSENT\"}",null).status());assertEquals(fresh,authContext(c.get("/api/auth/me")));
    }
    @Test void logoutAndRevocationNeverExposeUsableOldContext()throws Exception{
        var c=client(101);String old=authContext(c.get("/api/auth/me"));assertEquals(204,c.send("POST","/api/auth/logout",null,null).status());var loggedOut=c.get("/api/auth/me");assertEquals(401,loggedOut.status());assertTrue(loggedOut.headers().firstValue("X-Auth-Context").isEmpty());c.login(101);assertNotEquals(old,authContext(c.get("/api/auth/me")));var postSession=client(101);sessions.revokeAll(101);for(String path:List.of("/api/auth/me","/api/registrations/me","/api/registrations/me/11")){var r=c.get(path);assertEquals(401,r.status());assertTrue(r.headers().firstValue("X-Auth-Context").isEmpty());}assertEquals(401,postSession.send("POST","/api/events/1/registrations","{\"requestId\":\"revoked\",\"expectedState\":\"ABSENT\"}",null).status());
        // 标记本身不是凭据：无Cookie客户端即使发送旧标记仍不能读取本人数据。
        var r=HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/registrations/me")).header("X-Auth-Context",old).GET().build(),HttpResponse.BodyHandlers.ofString());assertEquals(401,r.statusCode());assertTrue(r.headers().firstValue("X-Auth-Context").isEmpty());
    }
    @ParameterizedTest @ValueSource(strings={"list","detail","me"})
    void inFlightResponseRetainsCapturedPrincipalDuringRealSessionAtoBtoA(String kind)throws Exception{
        current(11,1,101,"EFFECTIVE",null);current(12,2,102,"CANCELLED",null);history(12,1,2,"STUDENT_CANCEL","EFFECTIVE","CANCELLED","B私有原因");var c=client(101);String a1=authContext(c.get("/api/auth/me"));c.login(102);String b=authContext(c.get("/api/auth/me"));
        probe=kind;meClaimed.set(false);reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();String path=kind.equals("me")?"/api/auth/me":kind.equals("detail")?"/api/registrations/me/12":"/api/registrations/me";
        try{var future=pool.submit(()->c.get(path));assertTrue(reached.await(10,TimeUnit.SECONDS));assertEquals(102,capturedOwner);assertEquals(b,capturedContext);c.login(101);String a2=authContext(c.get("/api/auth/me"));assertNotEquals(a1,a2);assertNotEquals(b,a2);release.countDown();var response=future.get(10,TimeUnit.SECONDS);assertEquals(200,response.status());assertEquals(b,authContext(response));assertEquals(capturedContext,authContext(response));if(kind.equals("me"))assertEquals("102",response.json().get("userId").asText());else if(kind.equals("list"))assertEquals("12",data(response).get("items").get(0).get("registrationId").asText());else{assertEquals("12",data(response).get("current").get("registrationId").asText());assertEquals("B私有原因",data(response).get("history").get("items").get(0).get("ownCancellationReason").asText());}probe="";assertEquals("101",c.get("/api/auth/me").json().get("userId").asText());assertEquals(a2,authContext(c.get("/api/registrations/me")));}finally{release.countDown();probe="";pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
    }

    @Test void actualSessionInvalidationRemovesPrivateContextWithoutReauthentication()throws Exception{
        var c=client(101);String old=authContext(c.get("/api/auth/me"));assertNotNull(lastSeenSession);lastSeenSession.invalidate();
        for(String path:List.of("/api/auth/me","/api/registrations/me")){var r=c.get(path);assertEquals(401,r.status());assertTrue(r.headers().firstValue("X-Auth-Context").isEmpty());}
        c.login(101);assertNotEquals(old,authContext(c.get("/api/auth/me")));
    }

}
