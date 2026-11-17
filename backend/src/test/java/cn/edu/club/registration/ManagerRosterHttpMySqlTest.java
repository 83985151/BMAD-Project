package cn.edu.club.registration;

import cn.edu.club.security.*;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;
import static org.junit.jupiter.api.Assertions.*;

/** 本地真实Boot网络HTTP/Session/MySQL；数据夹具与实际写动作分开。 */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ManagerRosterHttpMySqlTest.Probes.class)
@DirtiesContext
@EnabledIfEnvironmentVariable(named="MANAGER_ROSTER_HTTP_MYSQL_TEST",matches="true")
class ManagerRosterHttpMySqlTest {
 static final ObjectMapper JSON=new ObjectMapper();
 static final String PASSWORD=UUID.randomUUID().toString();
 static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(PASSWORD);
 static final AtomicBoolean claimed=new AtomicBoolean(),rrSeen=new AtomicBoolean();
 static volatile String probe="";
 static volatile CountDownLatch reached=new CountDownLatch(0),release=new CountDownLatch(0);
 static volatile HttpSession session;
 static volatile long capturedUser;
 static volatile String capturedContext;
 @Autowired JdbcTemplate jdbc;
 @Autowired SessionRevocationService revocations;
 @LocalServerPort int port;
 @DynamicPropertySource static void database(DynamicPropertyRegistry p){
  var url=System.getenv("MANAGER_ROSTER_HTTP_TEST_URL");
  if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_manager_roster_http_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅新隔离库");
  p.add("spring.datasource.url",()->url);p.add("spring.datasource.username",()->System.getenv("MANAGER_ROSTER_HTTP_TEST_USER"));p.add("spring.datasource.password",()->System.getenv("MANAGER_ROSTER_HTTP_TEST_PASSWORD"));
 }
 static void pause(){reached.countDown();try{assertTrue(release.await(20,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}}
 @TestConfiguration static class Probes {
  @Bean @Primary Clock testClock(){return Clock.fixed(Instant.parse("2030-01-01T00:00:00.123Z"),ZoneOffset.UTC);}
  @Bean WebMvcConfigurer capture(){return new WebMvcConfigurer(){@Override public void addInterceptors(InterceptorRegistry r){r.addInterceptor(new HandlerInterceptor(){@Override public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler){
   if(req.getServletPath().equals("/api/auth/me"))session=req.getSession(false);
   if(req.getServletPath().matches("/api/manager/events/[^/]+/registrations")&&probe.equals("principal")&&claimed.compareAndSet(false,true)){
    var a=SecurityContextHolder.getContext().getAuthentication();assertInstanceOf(LoginAuthentication.class,a);capturedUser=((AuthenticatedUser)a.getPrincipal()).userId();capturedContext=((LoginAuthentication)a).authContext();pause();
   }return true;
  }});}};}
  @Bean static BeanPostProcessor repositoryProbe(){return new BeanPostProcessor(){@Override public Object postProcessAfterInitialization(Object bean,String name){
   if(!name.equals("managerRosterRepository"))return bean;
   var proxy=new ProxyFactory(bean);proxy.setProxyTargetClass(true);
   proxy.addAdvice((MethodInterceptor)call->{
    var j=((org.springframework.context.ApplicationContext)Holder.context).getBean(JdbcTemplate.class);
    j.execute((ConnectionCallback<Void>)c->{assertFalse(c.getAutoCommit());assertTrue(c.isReadOnly());assertEquals(java.sql.Connection.TRANSACTION_REPEATABLE_READ,c.getTransactionIsolation());rrSeen.set(true);return null;});
    Object answer=call.proceed();
    if(probe.equals("snapshot")&&claimed.compareAndSet(false,true))pause();
    return answer;
   });return proxy.getProxy();
  }};}
  @Bean Holder holder(org.springframework.context.ApplicationContext c){Holder.context=c;return new Holder();}
 }
 static class Holder {static volatile org.springframework.context.ApplicationContext context;}
 @BeforeEach void reset(){
  probe="";release.countDown();claimed.set(false);rrSeen.set(false);session=null;
  for(var table:List.of("registration_cancellation_request","registration_request","registration_history","registration_current","registration_queue","event_cancellation_history","event_review_history","club_event","club_organizer","club","app_user"))jdbc.update("DELETE FROM "+table);
  for(int id=101;id<=105;id++)user(id,"STUDENT");
  user(201,"ADMIN");for(int id=202;id<=204;id++)user(id,"CLUB_MANAGER");
  jdbc.update("INSERT INTO club(club_id,name) VALUES(7,'名单社团'),(8,'其他社团')");
  jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES(202,7),(203,8)");
  for(int id=1;id<=3;id++)jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,title,content,location,starts_at,deadline,capacity,created_at) VALUES(?,?,'PUBLISHED',?,'内容','教室','2030-01-03','2030-01-02',3,'2029-12-01')",id,id==3?8:7,"活动"+id);
  assertEquals(10,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1 AND version IS NOT NULL",Integer.class));
 }
 void user(int id,String role){jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES(?,?,?,?)",id,"roster"+id,HASH,role);}
 void current(long id,long user,String state,Long seq){jdbc.update("INSERT INTO registration_current(registration_id,event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES(?,1,?,1,1,?,'2030-01-01 00:00:00.123',?)",id,user,state,seq);}
 void history(long id,long round,long version,String action,String from,String to,String reason){jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,reason) VALUES(?,?,?,?,?,?,'2030-01-01 00:00:00.123',101,?)",id,round,version,action,from,to,reason);}
 void mixed(){
  current(11,101,"EFFECTIVE",null);current(12,102,"PROMOTED",1L);current(13,103,"WAITLISTED",3L);current(14,104,"WAITLISTED",9L);current(15,105,"CANCELLED",12L);
  history(11,1,1,"REGISTER",null,"EFFECTIVE",null);history(12,1,1,"REGISTER",null,"WAITLISTED",null);history(12,1,2,"PROMOTE","WAITLISTED","PROMOTED",null);
  jdbc.update("UPDATE registration_current SET version_no=2 WHERE registration_id=12");
  history(13,1,1,"REGISTER",null,"WAITLISTED",null);history(14,1,1,"REGISTER",null,"WAITLISTED",null);
  history(15,1,1,"REGISTER",null,"EFFECTIVE",null);history(15,1,2,"STUDENT_CANCEL","EFFECTIVE","CANCELLED","私密原因不得披露");
  history(15,2,3,"REAPPLY","CANCELLED","WAITLISTED",null);history(15,2,4,"STUDENT_CANCEL","WAITLISTED","CANCELLED","第二轮私密");
  jdbc.update("UPDATE registration_current SET round_no=2,version_no=4,registered_at='2030-01-01 00:02:00.123' WHERE registration_id=15");
  jdbc.update("UPDATE registration_history SET occurred_at=CASE WHEN round_no=1 AND action='REGISTER' THEN '2030-01-01 00:00:00.123' WHEN round_no=1 THEN '2030-01-01 00:01:00.123' WHEN action='REAPPLY' THEN '2030-01-01 00:02:00.123' ELSE '2030-01-01 00:03:00.123' END WHERE registration_id=15");
 }
 record Response(int status,JsonNode json,HttpHeaders headers){}
 class Client {
  final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();String csrf;
  Response send(String method,String path,String body,String match)throws Exception{
   var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(25));
   if(csrf!=null)b.header("X-CSRF-TOKEN",csrf);if(body!=null)b.header("Content-Type","application/json");if(match!=null)b.header("If-Match",match);
   var r=http.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
   if(path.contains("/registrations")||path.equals("/api/auth/me"))assertTrue(r.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
   return new Response(r.statusCode(),r.body().isEmpty()?null:JSON.readTree(r.body()),r.headers());
  }
  Response get(String p)throws Exception{return send("GET",p,null,null);}
  void login(int id)throws Exception{csrf=get("/api/auth/csrf").json().get("token").asText();assertEquals(200,send("POST","/api/auth/login",JSON.writeValueAsString(Map.of("username","roster"+id,"password",PASSWORD)),null).status());csrf=get("/api/auth/csrf").json().get("token").asText();assertEquals(""+id,get("/api/auth/me").json().get("userId").asText());}
 }
 Client client(int id)throws Exception{var c=new Client();c.login(id);return c;}
 String path(String view){return "/api/manager/events/1/registrations?view="+view;}
 JsonNode data(Response r){assertEquals(200,r.status(),()->String.valueOf(r.json()));assertEquals("REGISTRATION_ROSTER",r.json().get("code").asText());return r.json().get("data");}
 static Set<String> fields(JsonNode n){var s=new HashSet<String>();n.fieldNames().forEachRemaining(s::add);return s;}
 List<Map<String,Object>> snapshot(){var result=new ArrayList<Map<String,Object>>();for(var table:List.of("registration_cancellation_request","registration_request","registration_history","registration_current","registration_queue","club_event","event_cancellation_history","event_review_history","club","club_organizer","app_user"))for(var row:jdbc.queryForList("SELECT * FROM "+table+" ORDER BY 1,2")){var r=new LinkedHashMap<String,Object>();r.put("table",table);row.forEach((k,v)->r.put(k,v instanceof byte[] a?HexFormat.of().formatHex(a):v));result.add(r);}return result;}
 @Test void mixedWhiteListsHistoryAndDynamicPositionsAreZeroWrite()throws Exception{
  mixed();var c=client(202);var before=snapshot();
  for(var view:List.of("EFFECTIVE","WAITLISTED","HISTORY")){
   var d=data(c.get(path(view)));assertEquals(Set.of("activity","summary","view","evaluatedAt","page","size","totalElements","totalPages","items"),fields(d));
   assertEquals(Set.of("eventId","title","lifecycle","registrationClosed","capacity","publicCancellationReason"),fields(d.get("activity")));assertEquals(Set.of("effectiveCount","waitlistedCount"),fields(d.get("summary")));
   assertEquals(2,d.at("/summary/effectiveCount").asInt());assertEquals(2,d.at("/summary/waitlistedCount").asInt());assertTrue(d.get("evaluatedAt").asText().matches("[0-9]{4}-[0-9T:.-]+[.][0-9]{3}Z"));assertTrue(Duration.between(Instant.parse(d.get("evaluatedAt").asText()),Instant.now()).abs().getSeconds()<30);
   if(!view.equals("HISTORY"))for(var row:d.get("items")){assertEquals(Set.of("registrationId","studentIdentifier","round","participationState","registeredAt","waitlistPosition"),fields(row));assertTrue(row.get("registrationId").isTextual());assertTrue(row.get("studentIdentifier").asText().startsWith("roster"));}
   else for(var row:d.get("items"))assertEquals(Set.of("historyId","registrationId","studentIdentifier","round","versionAfter","action","fromState","toState","occurredAt","roundRegisteredAt","isLatestRound","activityCancellationReason"),fields(row));
   assertFalse(d.toString().contains("私密"));assertEquals(before,snapshot());
  }
  var w=data(c.get(path("WAITLISTED"))).get("items");assertEquals("13",w.get(0).get("registrationId").asText());assertEquals(1,w.get(0).get("waitlistPosition").asInt());assertEquals(2,w.get(1).get("waitlistPosition").asInt());
  var h=data(c.get(path("HISTORY"))).get("items");assertEquals("2",h.get(0).get("round").asText());assertTrue(h.get(0).get("isLatestRound").asBoolean());assertFalse(h.get(2).get("isLatestRound").asBoolean());
  for(var row:h)if(row.get("registrationId").asText().equals("15")){assertEquals(row.get("round").asText().equals("1")?"2030-01-01T00:00:00.123Z":"2030-01-01T00:02:00.123Z",row.get("roundRegisteredAt").asText());if(row.get("action").asText().equals("STUDENT_CANCEL"))assertNotEquals(row.get("roundRegisteredAt").asText(),row.get("occurredAt").asText());}
  assertTrue(rrSeen.get());
 }
 @ParameterizedTest @ValueSource(strings={"EFFECTIVE","WAITLISTED","HISTORY"})
 void staticPaginationVisitsEveryRecordExactlyOnce(String view)throws Exception{
  for(int i=0;i<7;i++){user(300+i,"STUDENT");current(1000+i,300+i,view.equals("WAITLISTED")?"WAITLISTED":"EFFECTIVE",view.equals("WAITLISTED")?(long)(i*3+1):null);history(1000+i,1,1,"REGISTER",null,view.equals("WAITLISTED")?"WAITLISTED":"EFFECTIVE",null);}
  var c=client(202);Set<String> ids=new HashSet<>();var ordered=new ArrayList<Long>();var before=snapshot();
  for(int page=0;page<4;page++){var d=data(c.get(path(view)+"&page="+page+"&size=2"));assertEquals(7,d.get("totalElements").asInt());assertEquals(4,d.get("totalPages").asInt());for(var row:d.get("items")){var id=row.get(view.equals("HISTORY")?"historyId":"registrationId").asText();assertTrue(ids.add(id));ordered.add(Long.parseLong(id));}}
  assertEquals(7,ids.size());var sorted=new ArrayList<>(ordered);sorted.sort(view.equals("HISTORY")?Comparator.reverseOrder():Comparator.naturalOrder());assertEquals(sorted,ordered);
  assertEquals(0,data(c.get(path(view)+"&page=5&size=2")).get("items").size());assertEquals(before,snapshot());
 }
 @Test void permissionMatrixAndCurrentMembershipRefresh()throws Exception{
  mixed();var before=snapshot();assertEquals(401,new Client().get(path("EFFECTIVE")).status());
  for(int id:List.of(101,201))assertEquals(403,client(id).get(path("EFFECTIVE")).status());
  for(int id:List.of(203,204))assertEquals(404,client(id).get(path("EFFECTIVE")).status());
  var manager=client(202);data(manager.get(path("EFFECTIVE")));assertEquals(404,manager.get("/api/manager/events/999/registrations").status());assertEquals(before,snapshot());
  jdbc.update("UPDATE club_organizer SET club_id=8 WHERE user_id=202");assertEquals(404,manager.get(path("EFFECTIVE")).status());data(manager.get("/api/manager/events/3/registrations"));
  jdbc.update("UPDATE club_organizer SET club_id=7 WHERE user_id=202");jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=7");before=snapshot();assertEquals(2,data(manager.get(path("EFFECTIVE"))).get("items").size());assertEquals(before,snapshot());
  revocations.revokeAll(202);assertEquals(401,manager.get(path("EFFECTIVE")).status());
 }
 @Test void strictInputsAndPrecontrollerNoStore()throws Exception{
  var c=client(202);var before=snapshot();
  for(var query:List.of("?view=","?view=ALL","?view=EFFECTIVE&view=HISTORY","?page=01","?page=-1","?page=2147483647&size=100","?size=0","?size=101","?size=1&size=2","?clubId=7","?userId=101","?sort=id","?page=+1")){
   var r=c.get("/api/manager/events/1/registrations"+query);assertEquals(400,r.status(),query);assertEquals("INVALID_ROSTER_INPUT",r.json().get("code").asText());assertTrue(r.json().get("data").isNull());
  }
  for(var id:List.of("0","-1","01","x","9223372036854775808"))assertEquals(400,c.get("/api/manager/events/"+id+"/registrations").status());
  assertEquals(403,new Client().send("POST","/api/manager/events/1/registrations","{}",null).status());
  assertEquals(before,snapshot());
 }
 @Test void absentRoundStartAndLegacyCancelledEventDoNotInventHistory()throws Exception{
  current(11,101,"EFFECTIVE",null);history(11,1,2,"STUDENT_CANCEL","EFFECTIVE","CANCELLED","私密");
  jdbc.update("UPDATE club_event SET lifecycle='CANCELLED',public_cancellation_reason='公开取消' WHERE event_id=1");
  var c=client(202);var before=snapshot();
  assertEquals(0,data(c.get(path("EFFECTIVE"))).at("/summary/effectiveCount").asInt());assertEquals(0,data(c.get(path("WAITLISTED"))).get("items").size());
  var d=data(c.get(path("HISTORY")));assertEquals(1,d.get("items").size());assertTrue(d.at("/items/0/roundRegisteredAt").isNull());assertEquals("公开取消",d.at("/activity/publicCancellationReason").asText());assertTrue(d.at("/items/0/activityCancellationReason").isNull());assertEquals(before,snapshot());
 }
 Response register(Client c,String key,boolean reapply)throws Exception{return c.send("POST","/api/events/1/registrations",JSON.writeValueAsString(reapply?Map.of("requestId",key,"expectedState","CANCELLED","expectedRound","1","expectedVersion","2"):Map.of("requestId",key,"expectedState","ABSENT")),null);}
 Response cancel(Client c,String key)throws Exception{return c.send("POST","/api/events/1/registrations/cancel",JSON.writeValueAsString(Map.of("requestId",key,"expectedRound","1","expectedVersion","1","reason","学生私密")),null);}
 @Test void actualCancellationPromotionReapplyAndCapacityRefresh()throws Exception{
  jdbc.update("UPDATE club_event SET capacity=1 WHERE event_id=1");
  var a=client(101);var b=client(102);var d=client(103);var m=client(202);
  assertEquals(201,register(a,"a",false).status());assertEquals(201,register(b,"b",false).status());assertEquals(201,register(d,"d",false).status());
  assertEquals(200,cancel(a,"cancel").status());var effective=data(m.get(path("EFFECTIVE")));assertEquals("roster102",effective.at("/items/0/studentIdentifier").asText());assertEquals("PROMOTED",effective.at("/items/0/participationState").asText());assertEquals(1,effective.at("/summary/waitlistedCount").asInt());
  assertEquals(201,register(a,"reapply",true).status());var w=data(m.get(path("WAITLISTED")));assertEquals("roster103",w.at("/items/0/studentIdentifier").asText());assertEquals("roster101",w.at("/items/1/studentIdentifier").asText());assertEquals("2",w.at("/items/1/round").asText());assertEquals(2,w.at("/items/1/waitlistPosition").asInt());
  var token=m.get("/api/manager/events/1/capacity").json().at("/event/editToken").asText();assertEquals(200,m.send("PATCH","/api/manager/events/1/capacity","{\"capacity\":3}",token).status());
  effective=data(m.get(path("EFFECTIVE")));assertEquals(3,effective.at("/summary/effectiveCount").asInt());assertEquals(0,effective.at("/summary/waitlistedCount").asInt());assertEquals(3,effective.get("items").size());
  assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state IN ('EFFECTIVE','PROMOTED')",Integer.class));
  var h=data(m.get(path("HISTORY"))).get("items");var actions=new HashSet<String>();h.forEach(row->actions.add(row.get("action").asText()));assertTrue(actions.containsAll(Set.of("STUDENT_CANCEL","PROMOTE","REAPPLY")));assertFalse(h.toString().contains("学生私密"));
  var before=snapshot();data(m.get(path("EFFECTIVE")));data(m.get(path("HISTORY")));assertEquals(before,snapshot());
 }
 @Test void actualClosureCancellationAndEventInvalidationRefresh()throws Exception{
  jdbc.update("UPDATE club_event SET capacity=1 WHERE event_id=1");
  var a=client(101);var b=client(102);var d=client(103);var m=client(202);var admin=client(201);
  assertEquals(201,register(a,"a",false).status());assertEquals(201,register(b,"b",false).status());assertEquals(201,register(d,"d",false).status());
  var token=m.get("/api/manager/events/1/registration-closure").json().get("closureToken").asText();assertEquals(200,m.send("POST","/api/manager/events/1/registration-closure","{}",token).status());
  assertEquals(200,cancel(a,"closed-cancel").status());var view=data(m.get(path("WAITLISTED")));assertEquals(0,view.at("/summary/effectiveCount").asInt());assertEquals(2,view.get("items").size());assertTrue(view.at("/activity/registrationClosed").asBoolean());assertEquals(409,register(client(104),"closed",false).status());
  token=admin.get("/api/admin/event-cancellations/1").json().get("cancellationToken").asText();assertEquals(200,admin.send("POST","/api/admin/event-cancellations/1/cancel","{\"reason\":\"公开原因\"}",token).status());
  assertEquals(0,data(m.get(path("EFFECTIVE"))).get("items").size());assertEquals(0,data(m.get(path("WAITLISTED"))).get("items").size());var history=data(m.get(path("HISTORY")));assertEquals("公开原因",history.at("/activity/publicCancellationReason").asText());int invalid=0;
  for(var row:history.get("items"))if(row.get("action").asText().equals("EVENT_CANCEL")){invalid++;assertEquals("EVENT_INVALIDATED",row.get("toState").asText());assertEquals("公开原因",row.get("activityCancellationReason").asText());}
  assertEquals(2,invalid);assertEquals("CANCELLED",jdbc.queryForObject("SELECT state FROM registration_current WHERE user_id=101",String.class));
 }
 @Test void actualMixedActivityInvalidationHistoryKeepsPriorStudentCancellation()throws Exception{
  jdbc.update("UPDATE club_event SET capacity=2 WHERE event_id=1");var m=client(202);var admin=client(201);
  var clients=new ArrayList<Client>();for(int id=101;id<=105;id++){var c=client(id);clients.add(c);assertEquals(201,register(c,"mixed-"+id,false).status());}
  assertEquals(200,cancel(clients.get(0),"prior-cancel").status());
  var before=data(m.get(path("EFFECTIVE")));assertEquals(2,before.get("items").size());assertEquals(2,before.at("/summary/waitlistedCount").asInt());
  var cancelledBefore=jdbc.queryForMap("SELECT * FROM registration_current WHERE user_id=101");
  var token=admin.get("/api/admin/event-cancellations/1").json().get("cancellationToken").asText();
  assertEquals(200,admin.send("POST","/api/admin/event-cancellations/1/cancel",JSON.writeValueAsString(Map.of("reason","公开失效")),token).status());
  assertEquals(0,data(m.get(path("EFFECTIVE"))).at("/summary/effectiveCount").asInt());assertEquals(0,data(m.get(path("WAITLISTED"))).at("/summary/waitlistedCount").asInt());
  var rows=data(m.get(path("HISTORY"))).get("items");var priorStates=new HashSet<String>();int invalid=0;
  for(var row:rows){if(row.get("action").asText().equals("EVENT_CANCEL")){invalid++;priorStates.add(row.get("fromState").asText());assertEquals("EVENT_INVALIDATED",row.get("toState").asText());assertEquals("公开失效",row.get("activityCancellationReason").asText());}else assertTrue(row.get("activityCancellationReason").isNull());}
  assertEquals(4,invalid);assertEquals(Set.of("EFFECTIVE","PROMOTED","WAITLISTED"),priorStates);assertFalse(rows.toString().contains("学生私密"));assertEquals(cancelledBefore,jdbc.queryForMap("SELECT * FROM registration_current WHERE user_id=101"));
  var snapshot=snapshot();data(m.get(path("HISTORY")));assertEquals(snapshot,snapshot());
 }
 @Test void oneReadonlyRRSnapshotSurvivesConcurrentCommittedWriter()throws Exception{
  current(11,101,"EFFECTIVE",null);var c=client(202);probe="snapshot";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();
  try{var pending=pool.submit(()->c.get(path("EFFECTIVE")));assertTrue(reached.await(10,TimeUnit.SECONDS));jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=2 WHERE registration_id=11");release.countDown();var old=data(pending.get(10,TimeUnit.SECONDS));assertEquals(1,old.at("/summary/effectiveCount").asInt());assertEquals(1,old.get("items").size());probe="";assertEquals(0,data(c.get(path("EFFECTIVE"))).get("items").size());assertTrue(rrSeen.get());}finally{probe="";release.countDown();pool.shutdownNow();}
 }
 @ParameterizedTest @ValueSource(strings={"SWITCH","SAME","ABA"})
 void responseMarkerAndRosterStayWithActualCapturedPrincipal(String mode)throws Exception{
  current(11,101,"EFFECTIVE",null);var c=client(202);var original=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();var saved=session;probe="principal";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();
  try{var pending=pool.submit(()->c.get(path("EFFECTIVE")));assertTrue(reached.await(10,TimeUnit.SECONDS));
   if(mode.equals("SAME"))c.login(202);else {c.login(203);if(mode.equals("ABA"))c.login(202);}
   release.countDown();var r=pending.get(10,TimeUnit.SECONDS);assertEquals(202,capturedUser);assertEquals(original,capturedContext);assertEquals(original,r.headers().firstValue("X-Auth-Context").orElseThrow());assertEquals("roster101",data(r).at("/items/0/studentIdentifier").asText());assertNotEquals(original,c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow());
  }finally{probe="";release.countDown();pool.shutdownNow();}
 }
 @Test void explainExistingIndexesAndNoWriteQueries()throws Exception{
  mixed();
  jdbc.update("UPDATE club_event SET capacity=500 WHERE event_id=1");
  for(int i=0;i<300;i++){user(1000+i,"STUDENT");String state=i%3==0?"EFFECTIVE":i%3==1?"WAITLISTED":"CANCELLED";current(2000+i,1000+i,state,state.equals("WAITLISTED")?(long)(100+i):null);history(2000+i,1,1,"REGISTER",null,state.equals("WAITLISTED")?"WAITLISTED":"EFFECTIVE",null);}
  var plans=new LinkedHashMap<String,Object>();
  String from=" FROM registration_current c JOIN club_event e ON e.event_id=c.event_id JOIN app_user u ON u.user_id=c.user_id WHERE e.event_id=? AND e.club_id=? ";
  String columns="SELECT c.registration_id,u.username,c.round_no,c.state,c.registered_at,CASE WHEN c.state='WAITLISTED' THEN (SELECT COUNT(*) FROM registration_current w WHERE w.event_id=c.event_id AND w.state='WAITLISTED' AND w.wait_seq<=c.wait_seq) ELSE NULL END position_now";
  plans.put("current",jdbc.queryForList("EXPLAIN "+columns+from+"AND e.lifecycle<>'CANCELLED' AND c.state IN ('EFFECTIVE','PROMOTED') ORDER BY c.registered_at ASC,c.registration_id ASC LIMIT ? OFFSET ?",1,7,20,0));
  plans.put("waitlisted",jdbc.queryForList("EXPLAIN "+columns+from+"AND e.lifecycle<>'CANCELLED' AND c.state='WAITLISTED' ORDER BY c.wait_seq ASC,c.registration_id ASC LIMIT ? OFFSET ?",1,7,20,0));
  plans.put("history",jdbc.queryForList("EXPLAIN SELECT h.history_id,h.registration_id,u.username,h.round_no,h.version_after,h.action,h.from_state,h.to_state,h.occurred_at,(SELECT MIN(s.occurred_at) FROM registration_history s WHERE s.registration_id=h.registration_id AND s.round_no=h.round_no AND s.action IN ('REGISTER','REAPPLY')) round_registered_at,(h.round_no=c.round_no) latest_round,CASE WHEN h.action='EVENT_CANCEL' THEN h.reason ELSE NULL END activity_reason FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id JOIN club_event e ON e.event_id=c.event_id JOIN app_user u ON u.user_id=c.user_id WHERE e.event_id=? AND e.club_id=? ORDER BY h.history_id DESC LIMIT ? OFFSET ?",1,7,20,0));
  plans.put("fixtureCurrentRows",jdbc.queryForObject("SELECT COUNT(*) FROM registration_current",Integer.class));plans.put("fixtureHistoryRows",jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));plans.put("note","生产完整投影含动态位置/本轮时间关联子查询的EXPLAIN；305当前记录，非规模性能/NFR证明，不因filesort擅自申请迁移");
  var out=Path.of(System.getenv("MANAGER_ROSTER_HTTP_EXPLAIN"));Files.writeString(out,JSON.writerWithDefaultPrettyPrinter().writeValueAsString(plans));
  assertFalse(plans.isEmpty());
 }
}
