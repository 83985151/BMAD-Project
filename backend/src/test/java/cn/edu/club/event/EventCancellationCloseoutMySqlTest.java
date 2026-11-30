package cn.edu.club.event;

import cn.edu.club.ClubEventApplication;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

/** 真实 HTTP；同步点与故障注入仅存在于测试源码。不会提供生产测试端点。 */
@SpringBootTest(classes={ClubEventApplication.class, EventCancellationCloseoutMySqlTest.Probes.class},
    webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named="STORY28_CLOSEOUT_MYSQL_TEST", matches="true")
class EventCancellationCloseoutMySqlTest {
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123Z");
    static final String BASE="/api/admin/event-cancellations/";
    static final List<String> TABLES=List.of("club_event","event_review_history","event_cancellation_history",
        "registration_current","registration_history","registration_request","registration_queue");
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encoder;
    @Autowired LockProbe locks;
    @Autowired AuditProbe audit;
    @Autowired Switches switches;
    @Autowired cn.edu.club.registration.application.RegistrationWriteService registrations;
    @LocalServerPort int port;
    long club,admin1,admin2;
    String password;
    Client first,second;
    final Map<Long,JsonNode> observedDetails=new HashMap<>();

    @DynamicPropertySource static void isolatedDatabase(DynamicPropertyRegistry registry){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_cancellation_[0-9a-f]{12}\\?.*"))
            throw new IllegalArgumentException("只允许隔离随机库；在 Boot 迁移前拒绝其他地址");
        registry.add("spring.datasource.url",()->url);
        registry.add("spring.datasource.username",()->System.getenv("CLUB_MANAGEMENT_TEST_USER"));
        registry.add("spring.datasource.password",()->System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));
    }

    static class Switches {
        volatile boolean missing; volatile String fault="",hit="";
        volatile Map<String,Object> stageFacts=Map.of();
    }
    static class LockProbe extends EventCreationRepository {
        final JdbcTemplate jdbc;
        volatile long target,ownerActor,waiterActor;
        volatile CompletableFuture<Long> owner=new CompletableFuture<>(),waiter=new CompletableFuture<>();
        volatile CountDownLatch releaseOwner=new CountDownLatch(1),waiterLocked=new CountDownLatch(1),releaseWaiter=new CountDownLatch(1);
        final AtomicBoolean ownerOnce=new AtomicBoolean(),waiterOnce=new AtomicBoolean();
        LockProbe(JdbcTemplate jdbc){super(jdbc);this.jdbc=jdbc;}
        void arm(long id,long ownerId,long waiterId){
            target=id;ownerActor=ownerId;waiterActor=waiterId;ownerOnce.set(false);waiterOnce.set(false);
            owner=new CompletableFuture<>();waiter=new CompletableFuture<>();releaseOwner=new CountDownLatch(1);
            waiterLocked=new CountDownLatch(1);releaseWaiter=new CountDownLatch(1);
        }
        void disarm(){target=0;releaseOwner.countDown();releaseWaiter.countDown();}
        public CompletableFuture<Long> ownerConnection(){return owner;}
        public CompletableFuture<Long> waiterConnection(){return waiter;}
        public void releaseFirst(){releaseOwner.countDown();}
        public boolean awaitSecondLock() throws InterruptedException{return waiterLocked.await(10,TimeUnit.SECONDS);}
        public void releaseSecond(){releaseWaiter.countDown();}
        public boolean[] entering(long id){
            if(id!=target)return new boolean[]{false,false};
            var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            long actor=((AuthenticatedUser)auth.getPrincipal()).userId();
            long connection=requireWriteTransaction();
            boolean holdOwner=actor==ownerActor && ownerOnce.compareAndSet(false,true);
            boolean holdWaiter=actor==waiterActor && waiterOnce.compareAndSet(false,true);
            if(holdWaiter)waiter.complete(connection);
            return new boolean[]{holdOwner,holdWaiter};
        }
        public void acquired(boolean[] flags,long connection){
            boolean holdOwner=flags[0],holdWaiter=flags[1];
            if(holdOwner){owner.complete(connection);await(releaseOwner);}
            if(holdWaiter){waiterLocked.countDown();await(releaseWaiter);}
        }
        @Override public Optional<Event> lock(long id){
            var flags=entering(id);
            var result=super.lock(id); // 真实服务自己获取活动锁，不由测试预先持锁。
            acquired(flags,requireWriteTransaction());
            return result;
        }
        static void await(CountDownLatch latch){
            try{if(!latch.await(25,TimeUnit.SECONDS))throw new IllegalStateException("测试同步点超时");}
            catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
        }
    }
    static class RegistrationLockProbe extends JdbcEventRegistrationAccess {
        final LockProbe locks;
        RegistrationLockProbe(JdbcTemplate jdbc,LockProbe locks){super(jdbc);this.locks=locks;}
        @Override @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY,rollbackFor=Exception.class)
        public LockedEvent lockForRegistration(Long id){
            var flags=locks.entering(id);var value=super.lockForRegistration(id);
            locks.acquired(flags,locks.requireWriteTransaction());return value;
        }
    }
    static class AuditProbe extends EventCancellationRepository {
        final Switches switches;final JdbcTemplate jdbc;
        AuditProbe(JdbcTemplate jdbc,EventCreationRepository events,Switches s){super(jdbc,events);switches=s;this.jdbc=jdbc;}
        @Override public void cancel(long id,String reason){super.cancel(id,reason);fail("F01",id);}
        @Override public void append(long id,long actor,Instant now,String reason,String snapshot){
            fail("F03",id);super.append(id,actor,now,reason,snapshot);fail("F04",id);
        }
        @Override public Optional<Cancellation> latest(long id){var value=super.latest(id);if(value.isPresent())fail("F05",id);return value;}
        void fail(String stage,long id){if(stage.equals(switches.fault)){
            switches.hit=stage;
            switches.stageFacts=Map.of(
                "cancelledActivities",jdbc.queryForObject("SELECT COUNT(*) FROM club_event WHERE lifecycle='CANCELLED' AND event_id=?",Integer.class,id),
                "invalidatedRegistrations",jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='EVENT_INVALIDATED' AND event_id=?",Integer.class,id),
                "eventCancelHistories",jdbc.queryForObject("SELECT COUNT(*) FROM registration_history h JOIN registration_current r USING(registration_id) WHERE h.action='EVENT_CANCEL' AND r.event_id=?",Integer.class,id),
                "activityAudits",jdbc.queryForObject("SELECT COUNT(*) FROM event_cancellation_history WHERE event_id=?",Integer.class,id));
            throw new IllegalStateException("测试专用故障 "+stage);
        }}
    }
    @TestConfiguration(proxyBeanMethods=false) static class Probes {
        // 本机 JDK HttpClient 的内部 Unix-domain 管道不可用；保留真实 TCP HTTP。
        @Bean org.springframework.boot.web.client.RestTemplateBuilder testHttpBuilder(){
            return new org.springframework.boot.web.client.RestTemplateBuilder()
                .requestFactory(org.springframework.http.client.SimpleClientHttpRequestFactory.class);
        }
        @Bean Switches switches(){return new Switches();}
        @Bean @Primary LockProbe lockProbe(JdbcTemplate j){return new LockProbe(j);}
        @Bean @Primary RegistrationLockProbe registrationLockProbe(JdbcTemplate j,LockProbe l){return new RegistrationLockProbe(j,l);}
        @Bean @Primary AuditProbe auditProbe(JdbcTemplate j,LockProbe l,Switches s){return new AuditProbe(j,l,s);}
        @Bean @Primary BusinessTime fixedTime(){return new BusinessTime(Clock.fixed(NOW,ZoneOffset.UTC));}
        @Bean @Primary EventCancellationService closeoutCancellation(LockProbe e,AuditProbe a,EventReviewService r,
                cn.edu.club.registration.application.EventRegistrationInvalidationService production,
                AccessAuthorizer access,BusinessTime t,ObjectMapper mapper,Switches s){
            ObjectProvider<EventCancellationRegistrationPort> ports=new ObjectProvider<>(){
                @Override public EventCancellationRegistrationPort getObject(){return production;}
                @Override public Stream<EventCancellationRegistrationPort> stream(){return s.missing?Stream.empty():Stream.of(production);}
            };
            return new EventCancellationService(e,a,r,ports,access,t,mapper);
        }
    }
    @BeforeEach void reset() throws Exception {
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        assertTrue(url!=null && url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_cancellation_[0-9a-f]{12}\\?.*"));
        locks.disarm();switches.missing=false;switches.fault="";switches.hit="";switches.stageFacts=Map.of();observedDetails.clear();
        for(String t:List.of("registration_request","registration_history","registration_current","registration_queue",
                "event_cancellation_history","event_review_history","club_organizer","club_event","club","app_user"))jdbc.update("DELETE FROM "+t);
        password=UUID.randomUUID().toString();String hash=encoder.encode(password);
        for(String name:List.of("closeout_admin_1","closeout_admin_2"))jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,'ADMIN')",name,hash);
        admin1=user("closeout_admin_1");admin2=user("closeout_admin_2");assertNotEquals(admin1,admin2);
        jdbc.update("INSERT INTO club(name,status) VALUES ('Closeout','ACTIVE')");club=jdbc.queryForObject("SELECT club_id FROM club",Long.class);
        first=login("closeout_admin_1",admin1);second=login("closeout_admin_2",admin2);
        controls();
    }
    @AfterEach void unarm(){locks.disarm();switches.missing=false;switches.fault="";password=null;}
    long user(String name){return jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",Long.class,name);}
    void controls(){
        for(String lifecycle:List.of("PUBLISHED","CANCELLED")){
            jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed,public_cancellation_reason) VALUES (?,'Unrelated control','untouched','C','2031-01-03','2031-01-02',3,'2029-01-01',?,FALSE,?)",club,lifecycle,lifecycle.equals("CANCELLED")?"control-original-reason":null);
            long id=jdbc.queryForObject("SELECT MAX(event_id) FROM club_event",Long.class);
            for(String state:lifecycle.equals("PUBLISHED")?List.of("EFFECTIVE","WAITLISTED"):List.of("EVENT_INVALIDATED")){
                String name="control_"+state;
                jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT ?,password_hash,'STUDENT' FROM app_user WHERE user_id=?",name,admin1);
                jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,1,?,?,'2029-01-01',?)",id,user(name),state.equals("EVENT_INVALIDATED")?2:1,state,state.equals("WAITLISTED")?Integer.valueOf(5):null);
            }
            jdbc.update("INSERT INTO registration_queue(event_id,last_seq) VALUES (?,50)",id);
            jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST(CONCAT('control-',registration_id) AS BINARY),'FIRST','ABSENT',registration_id,1,registered_at FROM registration_current WHERE event_id=?",id);
            jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason) SELECT registration_id,1,version_no,IF(state='EVENT_INVALIDATED','EVENT_CANCEL','REGISTER'),IF(state='EVENT_INVALIDATED','EFFECTIVE',NULL),state,registered_at,?,wait_seq,'control-original-reason' FROM registration_current WHERE event_id=?",admin2,id);
            if(lifecycle.equals("CANCELLED")){
                jdbc.update("INSERT INTO event_cancellation_history(event_id,actor_user_id,cancelled_at,action,public_reason,snapshot) VALUES (?,?,'2029-01-01','CANCEL','control-original-reason','{\"fixture\":\"unrelated audit\"}')",id,admin2);
                jdbc.update("INSERT INTO event_review_history(event_id,actor_user_id,reviewed_at,action,opinion,snapshot) VALUES (?,?,'2028-01-01','APPROVE','control opinion','{\"fixture\":\"unrelated review\"}')",id,admin2);
            }
        }
    }
    long mixed(){
        jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed) VALUES (?,'Closeout','text','L','2031-01-03','2031-01-02',2,'2029-01-01','PUBLISHED',FALSE)",club);
        long id=jdbc.queryForObject("SELECT MAX(event_id) FROM club_event",Long.class);
        for(String state:List.of("EFFECTIVE","PROMOTED","WAITLISTED","CANCELLED","EVENT_INVALIDATED")){
            String name="sample_"+id+"_"+state;
            jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT ?,password_hash,'STUDENT' FROM app_user WHERE user_id=?",name,admin1);
            Integer sequence=switch(state){case "WAITLISTED"->9;case "PROMOTED"->8;case "EVENT_INVALIDATED"->41;default->null;};
            jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,3,7,?,'2029-01-01',?)",id,user(name),state,sequence);
        }
        jdbc.update("INSERT INTO registration_queue(event_id,last_seq) VALUES (?,77)",id);
        jdbc.update("""
            INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at)
            SELECT user_id,event_id,'REGISTER',CAST(CONCAT('round3-',registration_id) AS BINARY),'REAPPLY','CANCELLED',1,2,registration_id,3,registered_at
            FROM registration_current WHERE event_id=?
            """,id);
        jdbc.update("""
            INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason,executor_type,trigger_source)
            SELECT registration_id,round_no,version_no,
              CASE state WHEN 'PROMOTED' THEN 'PROMOTE' WHEN 'CANCELLED' THEN 'STUDENT_CANCEL' WHEN 'EVENT_INVALIDATED' THEN 'EVENT_CANCEL' ELSE 'REAPPLY' END,
              CASE state WHEN 'PROMOTED' THEN 'WAITLISTED' WHEN 'CANCELLED' THEN 'EFFECTIVE' WHEN 'EVENT_INVALIDATED' THEN 'EFFECTIVE' ELSE 'CANCELLED' END,
              state,registered_at,?,wait_seq,'original fixture history',IF(state='PROMOTED','SYSTEM',NULL),IF(state='PROMOTED','CAPACITY_INCREASE',NULL)
            FROM registration_current WHERE event_id=?
            """,admin1,id);
        return id;
    }
    Map<String,List<Map<String,Object>>> snapshot(){
        Map<String,List<Map<String,Object>>> data=new LinkedHashMap<>();
        for(String table:TABLES){
            String select=table.equals("registration_request")?
                "SELECT user_id,event_id,action,HEX(request_id) request_hex,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id":
                "SELECT * FROM "+table+" ORDER BY 1";
            data.put(table,jdbc.queryForList(select));
        }return data;
    }
    record Response(int status,JsonNode body){}
    class Client {
        final CookieManager cookies=new CookieManager(null,CookiePolicy.ACCEPT_ALL);
        String csrf;JsonNode identity;
        String session(){return cookies.getCookieStore().getCookies().stream().filter(c->c.getName().equals("JSESSIONID")).map(HttpCookie::getValue).findFirst().orElseThrow();}
        Response request(String method,String path,JsonNode body,String token,boolean useCsrf) throws Exception {
            URI uri=URI.create("http://127.0.0.1:"+port+path);
            var connection=(HttpURLConnection)uri.toURL().openConnection();
            try{
                connection.setConnectTimeout(5000);connection.setReadTimeout(35000);connection.setInstanceFollowRedirects(false);connection.setRequestMethod(method);
                for(var header:cookies.get(uri,Map.of()).entrySet())for(String value:header.getValue())connection.addRequestProperty(header.getKey(),value);
                if(token!=null)connection.setRequestProperty("If-Match",token);
                if(useCsrf && csrf!=null)connection.setRequestProperty("X-CSRF-TOKEN",csrf);
                if(body!=null){
                    connection.setRequestProperty("Content-Type","application/json");connection.setDoOutput(true);
                    try(var output=connection.getOutputStream()){output.write(json.writeValueAsBytes(body));}
                }
                int status=connection.getResponseCode();cookies.put(uri,connection.getHeaderFields());
                String text;
                try(var input=status>=400?connection.getErrorStream():connection.getInputStream()){
                    text=input==null?"":new String(input.readAllBytes(),StandardCharsets.UTF_8);
                }
                JsonNode parsed;
                try{parsed=text.isBlank()?json.nullNode():json.readTree(text);}
                catch(com.fasterxml.jackson.core.JsonProcessingException ex){if(status<400)throw ex;parsed=json.getNodeFactory().textNode(text);}
                return new Response(status,parsed);
            }finally{connection.disconnect();}
        }
        Response get(long id) throws Exception{return request("GET",BASE+id,null,null,false);}
        Response cancel(long id,String reason,String token) throws Exception{return request("POST",BASE+id+"/cancel",json.createObjectNode().put("reason",reason),token,true);}
    }
    Client login(String username,long expected) throws Exception {return login(username,expected,"ADMIN");}
    Client login(String username,long expected,String role) throws Exception {
        var c=new Client();var csrf=c.request("GET","/api/auth/csrf",null,null,false);assertEquals(200,csrf.status());c.csrf=csrf.body().path("token").asText();assertFalse(c.csrf.isBlank());
        assertEquals(200,c.request("POST","/api/auth/login",json.createObjectNode().put("username",username).put("password",password),null,true).status());
        c.csrf=c.request("GET","/api/auth/csrf",null,null,false).body().path("token").asText();
        var me=c.request("GET","/api/auth/me",null,null,false);assertEquals(200,me.status());assertEquals(expected,me.body().path("userId").asLong());assertEquals(role,me.body().path("role").asText());
        assertEquals("ACTIVE",me.body().path("accountStatus").asText());c.identity=me.body();return c;
    }
    String token(Client c,long id) throws Exception{var response=c.get(id);assertEquals(200,response.status());observedDetails.put(id,response.body().deepCopy());return response.body().path("cancellationToken").asText();}
    static long num(Map<String,Object> row,String field){return ((Number)row.get(field)).longValue();}
    static Map<String,Object> row(List<Map<String,Object>> rows,String key,long id){var found=rows.stream().filter(r->num(r,key)==id).toList();assertEquals(1,found.size());return found.get(0);}
    void assertCancelled(Map<String,List<Map<String,Object>>> before,Map<String,List<Map<String,Object>>> after,long id,long actor,String reason) throws Exception{
        for(String table:List.of("registration_request","registration_queue","event_review_history"))assertEquals(before.get(table),after.get(table),table);
        var oldIds=new HashSet<Long>();for(var old:before.get("registration_history")){oldIds.add(num(old,"history_id"));assertEquals(old,row(after.get("registration_history"),"history_id",num(old,"history_id")));}
        var added=after.get("registration_history").stream().filter(r->!oldIds.contains(num(r,"history_id"))).toList();assertEquals(before.get("registration_current").stream().filter(r->num(r,"event_id")==id && Set.of("EFFECTIVE","PROMOTED","WAITLISTED").contains(r.get("state"))).count(),added.size());
        assertEquals(before.get("registration_current").size(),after.get("registration_current").size());
        for(var old:before.get("registration_current")){
            var current=row(after.get("registration_current"),"registration_id",num(old,"registration_id"));
            if(num(old,"event_id")!=id || Set.of("CANCELLED","EVENT_INVALIDATED").contains(old.get("state"))){assertEquals(old,current);continue;}
            var expected=new LinkedHashMap<>(old);expected.put("state","EVENT_INVALIDATED");expected.put("version_no",num(old,"version_no")+1);assertEquals(expected,current);
            var h=row(added,"registration_id",num(old,"registration_id"));assertEquals("EVENT_CANCEL",h.get("action"));assertEquals(old.get("state"),h.get("from_state"));assertEquals("EVENT_INVALIDATED",h.get("to_state"));
            assertEquals(num(old,"round_no"),num(h,"round_no"));assertEquals(num(current,"version_no"),num(h,"version_after"));assertEquals(old.get("wait_seq"),h.get("wait_seq"));
            assertEquals(actor,num(h,"operator_user_id"));assertEquals(reason,h.get("reason"));assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),h.get("occurred_at"));assertNull(h.get("executor_type"));assertNull(h.get("trigger_source"));
        }
        var newAudits=after.get("event_cancellation_history").stream().filter(r->num(r,"event_id")==id).toList();assertEquals(1,newAudits.size());var a=newAudits.get(0);
        assertEquals(actor,num(a,"actor_user_id"));assertEquals("CANCEL",a.get("action"));assertEquals(reason,a.get("public_reason"));assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),a.get("cancelled_at"));
        assertNotNull(observedDetails.get(id));assertEquals(observedDetails.get(id),json.readTree((String)a.get("snapshot")),"完整取消前HTTP快照必须原样进入正式审计");
        assertEquals(before.get("event_cancellation_history").size()+1,after.get("event_cancellation_history").size());
        for(var old:before.get("event_cancellation_history"))assertEquals(old,row(after.get("event_cancellation_history"),"cancellation_id",num(old,"cancellation_id")));
        for(var old:before.get("club_event")){var expected=new LinkedHashMap<>(old);if(num(old,"event_id")==id){expected.put("lifecycle","CANCELLED");expected.put("public_cancellation_reason",reason);}assertEquals(expected,row(after.get("club_event"),"event_id",num(old,"event_id")));}
        assertEquals(num(row(before.get("registration_queue"),"event_id",id),"last_seq"),num(row(after.get("registration_queue"),"event_id",id),"last_seq"));
        assertEquals(HexFormat.of().formatHex(reason.getBytes(StandardCharsets.UTF_8)).toUpperCase(Locale.ROOT),jdbc.queryForObject("SELECT HEX(public_cancellation_reason) FROM club_event WHERE event_id=?",String.class,id));
    }
    void assertSuccess(Response response,long id,long actor,String reason){
        assertEquals(200,response.status());JsonNode body=response.body();
        assertEquals(json.valueToTree(ManagerEventController.EventView.from(locks.find(id,club).orElseThrow())),body.path("event"));
        assertEquals("CANCELLED",body.path("event").path("lifecycle").asText());assertEquals(Long.toString(id),body.path("event").path("eventId").asText());
        var stored=jdbc.queryForMap("SELECT * FROM event_cancellation_history WHERE event_id=?",id);var cancellation=body.path("cancellation");
        for(String key:List.of("cancellationId","eventId","actorUserId"))assertTrue(cancellation.path(key).isTextual());
        assertEquals(Long.toString(num(stored,"cancellation_id")),cancellation.path("cancellationId").asText());assertEquals(Long.toString(id),cancellation.path("eventId").asText());assertEquals(Long.toString(actor),cancellation.path("actorUserId").asText());
        assertEquals(NOW,Instant.parse(cancellation.path("cancelledAt").asText()));assertEquals("CANCEL",cancellation.path("action").asText());assertEquals(reason,cancellation.path("publicReason").asText());assertEquals(stored.get("snapshot"),cancellation.path("snapshot").asText());assertFalse(body.path("cancellationToken").asText().isBlank());
    }
    void evidence(String id,Map<String,Object> values) throws Exception {
        var result=new LinkedHashMap<String,Object>();result.put("case",id);result.put("baseline",System.getenv("STORY28_CLOSEOUT_SOURCE_REVISION"));result.put("execution","PASS");result.put("review",id.equals("STORY41-AC5-AC7")?"PENDING_B":"PENDING_C");
        result.put("scope","隔离真实 Boot HTTP/Session/CSRF 与生产 C 适配器；仅测试同步点/故障注入");result.putAll(values);
        // 活动审计快照可能包含内部快照令牌；原值已参与上方比较，共享副本仅脱敏该字段。
        JsonNode safe=json.valueToTree(result);redact(safe);
        Path path=Path.of(System.getenv("STORY28_CLOSEOUT_EVIDENCE_DIR"),id+".json");Files.writeString(path,json.writerWithDefaultPrettyPrinter().writeValueAsString(safe),StandardCharsets.UTF_8);
    }
    void redact(JsonNode node){if(node.isObject()){var obj=(com.fasterxml.jackson.databind.node.ObjectNode)node;obj.remove(List.of("snapshot","cancellationToken","editToken"));obj.elements().forEachRemaining(this::redact);}else if(node.isArray())node.elements().forEachRemaining(this::redact);}
    @Test void story41Ac5Ac7ReadOnlyChain() throws Exception {
        long id=mixed();String reason="Story4.1 AC5/AC7 同批真实链路补证😀";
        var cancellation=first.cancel(id,reason,token(first,id));
        assertSuccess(cancellation,id,admin1,reason);
        var committed=snapshot();
        var eventRow=row(committed.get("club_event"),"event_id",id);
        assertEquals("CANCELLED",eventRow.get("lifecycle"));
        assertEquals(reason,eventRow.get("public_cancellation_reason"));

        var list=first.request("GET","/api/admin/events?lifecycle=CANCELLED",null,null,false);
        assertEquals(200,list.status());assertTrue(list.body().isArray());
        var listed=new ArrayList<JsonNode>();list.body().forEach(item->{if(item.path("eventId").asText().equals(Long.toString(id)))listed.add(item);});
        assertEquals(1,listed.size());
        assertEquals("CANCELLED",listed.get(0).path("lifecycle").asText());
        assertEquals((String)eventRow.get("title"),listed.get(0).path("title").asText());
        assertEquals(((Number)eventRow.get("capacity")).intValue(),listed.get(0).path("capacity").asInt());

        var detail=first.request("GET","/api/admin/events/"+id,null,null,false);
        assertEquals(200,detail.status());
        assertEquals(Long.toString(id),detail.body().path("eventId").asText());
        assertEquals("CANCELLED",detail.body().path("lifecycle").asText());
        assertEquals((String)eventRow.get("content"),detail.body().path("content").asText());
        assertEquals(reason,detail.body().path("publicCancellationReason").asText());

        var afterReads=snapshot();
        assertEquals(committed,afterReads,"全局列表与详情GET前后七张相关业务表必须逐行相同");
        evidence("STORY41-AC5-AC7",Map.of(
            "http",Map.of("cancel",cancellation,"cancelledList",list,"detail",detail),
            "committedDatabaseState",Map.of("eventId",Long.toString(id),"lifecycle",eventRow.get("lifecycle"),
                "publicCancellationReason",eventRow.get("public_cancellation_reason"),
                "cancellationHistoryCount",committed.get("event_cancellation_history").stream().filter(r->num(r,"event_id")==id).count()),
            "beforeGetQueries",committed,"afterGetQueries",afterReads,"getQueriesChangedBusinessData",false));
    }
    @Test void twoAdminsFirstWins() throws Exception{race(false);}
    @Test void twoAdminsSecondWins() throws Exception{race(true);}
    void race(boolean swap) throws Exception {
        long id=mixed(),winner=swap?admin2:admin1,loser=swap?admin1:admin2;Client owner=swap?second:first,waiter=swap?first:second;
        String original=token(owner,id);assertEquals(original,token(waiter,id));assertNotEquals(first.csrf,second.csrf);assertNotEquals(first.session(),second.session());
        String reason=swap?"管理员乙先取消，公开原因😀":"管理员甲先取消，公开原因😀";
        var before=snapshot();locks.arm(id,winner,loser);var pool=Executors.newFixedThreadPool(2);
        Map<String,Object> lock;Response a,b;Map<String,List<Map<String,Object>>> afterWinner;
        try{
            Future<Response> f=pool.submit(()->owner.cancel(id,reason,original));long held=locks.ownerConnection().get(10,TimeUnit.SECONDS);
            Future<Response> g=pool.submit(()->waiter.cancel(id,"后到管理员不同原因",original));long waiting=locks.waiterConnection().get(10,TimeUnit.SECONDS);
            assertNotEquals(held,waiting);
            String schema=jdbc.queryForObject("SELECT DATABASE()",String.class),url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
            EventCancellationProductionMySqlTest.schema=schema;
            EventCancellationProductionMySqlTest.observer=new JdbcTemplate(new DriverManagerDataSource(url.replace("/"+schema+"?","/performance_schema?"),System.getenv("CLUB_MANAGEMENT_OBSERVER_USER"),System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD")));
            EventCancellationProductionMySqlTest.confirmLockWait(swap?"R07B":"R07A",held,locks.waiterConnection(),g,"club_event",id);
            lock=new LinkedHashMap<>(EventCancellationProductionMySqlTest.lockWaitRows(held,waiting,"club_event",id).get(0));
            locks.releaseFirst();a=f.get(10,TimeUnit.SECONDS);assertEquals(200,a.status());
            assertTrue(locks.awaitSecondLock());afterWinner=snapshot();locks.releaseSecond();b=g.get(10,TimeUnit.SECONDS);assertEquals(200,b.status());
        }finally{locks.disarm();pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
        var after=snapshot();assertEquals(a.body(),b.body());assertEquals(afterWinner,after,"后到管理员七表零写入");assertCancelled(before,after,id,winner,reason);assertSuccess(a,id,winner,reason);assertSuccess(b,id,winner,reason);
        var proof=new LinkedHashMap<String,Object>();
        proof.put("requests",List.of(Map.of("identity",owner.identity,"reason",reason,"ifMatch","<redacted: same original token verified>"),Map.of("identity",waiter.identity,"reason","后到管理员不同原因","ifMatch","<redacted: same original token verified>")));
        proof.put("winnerUserId",winner);proof.put("loserUserId",loser);proof.put("independentAuthenticatedSessions",true);proof.put("commonOriginalTokenConfirmed",true);
        proof.put("lockWait",lock);proof.put("winnerResponse",a);proof.put("repeatResponse",b);proof.put("before",before);proof.put("afterWinnerCommit",afterWinner);proof.put("afterBothRequests",after);
        evidence(swap?"R07B":"R07A",proof);
    }
    <T>T trusted(Client client,String role,Supplier<T> action){
        var holder=org.springframework.security.core.context.SecurityContextHolder.getContext();var prior=holder.getAuthentication();
        var principal=new AuthenticatedUser(client.identity.path("userId").asLong(),client.identity.path("username").asText(),"",UserRole.valueOf(role),AccountStatus.ACTIVE);
        holder.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{holder.setAuthentication(prior);}
    }
    cn.edu.club.registration.application.RegistrationWriteService.Result register(Client student,long id){
        return trusted(student,"STUDENT",()->registrations.register(new cn.edu.club.registration.application.RegistrationWriteService.Command(
            student.identity.path("userId").asLong(),id,new cn.edu.club.registration.domain.RegistrationFacts.Request("closeout-first",cn.edu.club.registration.domain.RegistrationFacts.Preconditions.absent()))));
    }
    Map<String,Object> observe(String name,long id,long owner,CompletableFuture<Long> waiting,Future<?> future) throws Exception{
        String schema=jdbc.queryForObject("SELECT DATABASE()",String.class),url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        EventCancellationProductionMySqlTest.schema=schema;
        EventCancellationProductionMySqlTest.observer=new JdbcTemplate(new DriverManagerDataSource(url.replace("/"+schema+"?","/performance_schema?"),System.getenv("CLUB_MANAGEMENT_OBSERVER_USER"),System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD")));
        EventCancellationProductionMySqlTest.confirmLockWait(name,owner,waiting,future,"club_event",id);
        return new LinkedHashMap<>(EventCancellationProductionMySqlTest.lockWaitRows(owner,waiting.get(10,TimeUnit.SECONDS),"club_event",id).get(0));
    }
    @Test void registrationBeforeCancellation() throws Exception{otherRace("R01");}
    @Test void cancellationBeforeRegistration() throws Exception{otherRace("R02");}
    @Test void closureBeforeCancellation() throws Exception{otherRace("R05");}
    @Test void cancellationBeforeClosure() throws Exception{otherRace("R06");}
    void otherRace(String name) throws Exception{
        boolean registration=name.equals("R01")||name.equals("R02"),cancelFirst=name.equals("R02")||name.equals("R06");
        String actorName=registration?"closeout_new_student":"closeout_manager",role=registration?"STUDENT":"CLUB_MANAGER";
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT ?,password_hash,? FROM app_user WHERE user_id=?",actorName,role,admin1);
        long actor=user(actorName);if(!registration)jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (?,?)",actor,club);
        Client other=login(actorName,actor,role);long id=mixed();String cancelToken=token(first,id);
        String closePath="/api/manager/events/"+id+"/registration-closure";
        String closeToken=registration?null:other.request("GET",closePath,null,null,false).body().path("closureToken").asText();
        var before=snapshot();String reason="报名或关闭竞争取消，公开原因😀";
        Callable<Object> cancel=()->first.cancel(id,reason,cancelToken);
        Callable<Object> competing=()->registration?register(other,id):other.request("POST",closePath,json.createObjectNode(),closeToken,true);
        locks.arm(id,cancelFirst?admin1:actor,cancelFirst?actor:admin1);
        var pool=Executors.newFixedThreadPool(2);Object ownerResult,waitingResult;Map<String,List<Map<String,Object>>> afterFirst;Map<String,Object> lock;
        try{
            var f=pool.submit(cancelFirst?cancel:competing);long held=locks.ownerConnection().get(10,TimeUnit.SECONDS);
            var g=pool.submit(cancelFirst?competing:cancel);lock=observe(name,id,held,locks.waiterConnection(),g);
            locks.releaseFirst();ownerResult=f.get(10,TimeUnit.SECONDS);assertTrue(locks.awaitSecondLock());afterFirst=snapshot();locks.releaseSecond();waitingResult=g.get(10,TimeUnit.SECONDS);
        }finally{locks.disarm();pool.shutdownNow();assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS));}
        var after=snapshot();Response refreshed=null;
        if(cancelFirst){
            assertEquals(200,assertInstanceOf(Response.class,ownerResult).status());assertCancelled(before,afterFirst,id,admin1,reason);assertSuccess((Response)ownerResult,id,admin1,reason);assertEquals(afterFirst,after,"拒绝后七表零写入");
            if(registration){var result=assertInstanceOf(cn.edu.club.registration.application.RegistrationWriteService.Result.class,waitingResult);assertEquals(cn.edu.club.registration.application.RegistrationWriteService.Outcome.DECISION_ONLY,result.outcome());assertEquals(cn.edu.club.registration.domain.RegistrationDecision.Kind.EVENT_CANCELLED,result.decision().orElseThrow().kind());assertTrue(result.decision().orElseThrow().reasons().contains(cn.edu.club.registration.domain.RegistrationDecision.Reason.EVENT_CANCELLED));assertTrue(result.current().isEmpty());}
            else{var response=assertInstanceOf(Response.class,waitingResult);assertEquals(409,response.status());assertEquals("EVENT_CONFLICT",response.body().path("code").asText());}
        }else if(registration){
            var result=assertInstanceOf(cn.edu.club.registration.application.RegistrationWriteService.Result.class,ownerResult);assertEquals(cn.edu.club.registration.application.RegistrationWriteService.Outcome.CREATED,result.outcome());
            var fresh=afterFirst.get("registration_current").stream().filter(r->num(r,"user_id")==actor).toList();assertEquals(1,fresh.size());var current=fresh.get(0);
            assertEquals("WAITLISTED",current.get("state"));assertEquals(1,num(current,"round_no"));assertEquals(1,num(current,"version_no"));assertEquals(78,num(current,"wait_seq"));assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),current.get("registered_at"));
            for(var old:before.get("registration_current"))assertEquals(old,row(afterFirst.get("registration_current"),"registration_id",num(old,"registration_id")));
            for(var old:before.get("registration_history"))assertEquals(old,row(afterFirst.get("registration_history"),"history_id",num(old,"history_id")));
            assertEquals(before.get("registration_current").size()+1,afterFirst.get("registration_current").size());assertEquals(before.get("registration_history").size()+1,afterFirst.get("registration_history").size());
            assertEquals(before.get("registration_request").size()+1,afterFirst.get("registration_request").size());for(var old:before.get("registration_request"))assertTrue(afterFirst.get("registration_request").contains(old),"报名不得改写其他请求关联");
            for(String table:List.of("club_event","event_review_history","event_cancellation_history"))assertEquals(before.get(table),afterFirst.get(table),"报名不得写活动或原审计");
            for(var old:before.get("registration_queue")){var expected=new LinkedHashMap<>(old);if(num(old,"event_id")==id){assertEquals(77,num(old,"last_seq"));expected.put("last_seq",78L);}assertEquals(expected,row(afterFirst.get("registration_queue"),"event_id",num(old,"event_id")));}
            var histories=afterFirst.get("registration_history").stream().filter(r->num(r,"registration_id")==num(current,"registration_id")).toList();assertEquals(1,histories.size());var h=histories.get(0);assertEquals("REGISTER",h.get("action"));assertEquals("WAITLISTED",h.get("to_state"));assertEquals(1,num(h,"round_no"));assertEquals(1,num(h,"version_after"));assertEquals(actor,num(h,"operator_user_id"));assertEquals(78,num(h,"wait_seq"));assertNull(h.get("executor_type"));assertNull(h.get("trigger_source"));
            var requests=afterFirst.get("registration_request").stream().filter(r->num(r,"user_id")==actor).toList();assertEquals(1,requests.size());var request=requests.get(0);assertEquals(num(current,"registration_id"),num(request,"registration_id"));assertEquals(1,num(request,"success_round"));assertEquals("ABSENT",request.get("expected_state"));assertEquals("FIRST",request.get("intent_type"));assertEquals(HexFormat.of().formatHex("closeout-first".getBytes(StandardCharsets.UTF_8)).toUpperCase(Locale.ROOT),request.get("request_hex"));
            assertNull(h.get("from_state"));assertNull(h.get("reason"));assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),h.get("occurred_at"));
            assertEquals(id,num(request,"event_id"));assertEquals("REGISTER",request.get("action"));assertNull(request.get("expected_round"));assertNull(request.get("expected_version"));assertEquals(LocalDateTime.ofInstant(NOW,ZoneOffset.UTC),request.get("created_at"));
            assertEquals(200,assertInstanceOf(Response.class,waitingResult).status());assertCancelled(afterFirst,after,id,admin1,reason);assertSuccess((Response)waitingResult,id,admin1,reason);
        }else{
            assertEquals(200,assertInstanceOf(Response.class,ownerResult).status());
            for(String table:TABLES)if(!table.equals("club_event"))assertEquals(before.get(table),afterFirst.get(table));
            var expected=new LinkedHashMap<>(row(before.get("club_event"),"event_id",id));expected.put("registration_closed",true);assertEquals(expected,row(afterFirst.get("club_event"),"event_id",id));
            var stale=assertInstanceOf(Response.class,waitingResult);assertEquals(409,stale.status());assertEquals("EVENT_CONFLICT",stale.body().path("code").asText());assertEquals(afterFirst,after);
            refreshed=first.cancel(id,reason,token(first,id));assertEquals(200,refreshed.status());assertCancelled(afterFirst,snapshot(),id,admin1,reason);assertSuccess(refreshed,id,admin1,reason);
        }
        var proof=new LinkedHashMap<String,Object>();proof.put("scope",registration?"真实报名内部服务与取消HTTP；可信学生ID由实际登录核对，不冒充报名HTTP验收":"真实关闭与取消HTTP；关闭先提交使原取消token失效，核实后重试取消");
        proof.put("otherIdentity",other.identity);proof.put("lockWait",lock);proof.put("ownerResult",ownerResult);proof.put("waitingResult",waitingResult);proof.put("refreshedCancellation",refreshed);proof.put("before",before);proof.put("afterFirstCommit",afterFirst);proof.put("afterBothInitialActions",after);proof.put("final",snapshot());evidence(name,proof);
    }
    @Test void closedOnly() throws Exception{variant("S02-CLOSED");}
    @Test void expiredOnly() throws Exception{variant("S02-EXPIRED");}
    @Test void disabledClubOnly() throws Exception{variant("S02-DISABLED-CLUB");}
    void variant(String name) throws Exception{
        long id=mixed();if(name.endsWith("CLOSED"))jdbc.update("UPDATE club_event SET registration_closed=TRUE WHERE event_id=?",id);
        else if(name.endsWith("EXPIRED"))jdbc.update("UPDATE club_event SET deadline='2020-01-01',starts_at='2020-01-02' WHERE event_id=?",id);
        else jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=?",club);
        var before=snapshot();var clubs=jdbc.queryForList("SELECT * FROM club ORDER BY club_id");var response=first.cancel(id,"独立边界取消，公开原因😀",token(first,id));assertEquals(200,response.status());var after=snapshot();assertCancelled(before,after,id,admin1,"独立边界取消，公开原因😀");assertSuccess(response,id,admin1,"独立边界取消，公开原因😀");assertEquals(clubs,jdbc.queryForList("SELECT * FROM club ORDER BY club_id"));
        evidence(name,Map.of("before",before,"after",after,"clubRows",clubs,"http",response));
    }
    @Test void missingAdapterAfterRealCancellationIsReadOnly() throws Exception{
        long id=mixed();var initial=snapshot();String old=token(first,id);var original=first.cancel(id,"C真实失效后的原始公开原因😀",old);assertSuccess(original,id,admin1,"C真实失效后的原始公开原因😀");var before=snapshot();assertCancelled(initial,before,id,admin1,"C真实失效后的原始公开原因😀");
        switches.missing=true;var repeat=second.cancel(id,"不得覆盖的新原因",old);assertEquals(200,repeat.status());assertEquals(original.body(),repeat.body());assertSuccess(repeat,id,admin1,"C真实失效后的原始公开原因😀");var afterRepeat=snapshot();assertEquals(before,afterRepeat);
        long fresh=mixed();String freshToken=token(first,fresh);var beforeReject=snapshot();var reject=first.cancel(fresh,"首次取消应拒绝",freshToken);assertEquals(409,reject.status());assertEquals("EVENT_CANCELLATION_DEPENDENCY_NOT_READY",reject.body().path("code").asText());assertEquals(beforeReject,snapshot());
        evidence("S04",Map.of("beforeRealCancellation",initial,"original",original,"beforeRepeat",before,"afterRepeat",afterRepeat,"repeat",repeat,"beforeFirstReject",beforeReject,"afterFirstReject",snapshot(),"rejected",reject));
    }
    @Test void failureAfterActivityWrite() throws Exception{rollback("F01");}
    @Test void failureAfterRegistrationHistory() throws Exception{rollback("F03");}
    @Test void failureAfterCancellationAudit() throws Exception{rollback("F04");}
    @Test void failureDuringFinalRead() throws Exception{rollback("F05");}
    void rollback(String stage) throws Exception{
        long id=mixed();String original=token(first,id);var before=snapshot();switches.fault=stage;
        var response=first.cancel(id,"精确阶段回滚，公开原因😀",original);assertEquals(500,response.status());assertEquals(stage,switches.hit);
        assertEquals(Map.of("cancelledActivities",1,"invalidatedRegistrations",stage.equals("F01")?1:4,"eventCancelHistories",stage.equals("F01")?1:4,"activityAudits",Set.of("F04","F05").contains(stage)?1:0),switches.stageFacts);
        switches.fault="";var after=snapshot();assertEquals(before,after);
        assertEquals(original,token(first,id));evidence(stage,Map.of("faultStage",stage,"transactionFactsAtFault",switches.stageFacts,"http",response,"before",before,"after",after));
    }
}
