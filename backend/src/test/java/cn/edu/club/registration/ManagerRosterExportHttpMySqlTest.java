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
@Import(ManagerRosterExportHttpMySqlTest.Probes.class)
@DirtiesContext
@EnabledIfEnvironmentVariable(named="MANAGER_ROSTER_EXPORT_HTTP_MYSQL_TEST",matches="true")
class ManagerRosterExportHttpMySqlTest {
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
 @Autowired cn.edu.club.registration.application.ManagerRosterService rosterService;
 @Autowired SessionRevocationService revocations;
 @LocalServerPort int port;
 @DynamicPropertySource static void database(DynamicPropertyRegistry p){
  var url=System.getenv("MANAGER_ROSTER_EXPORT_HTTP_TEST_URL");
  if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_manager_roster_export_http_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅新隔离库");
  p.add("spring.datasource.url",()->url);p.add("spring.datasource.username",()->System.getenv("MANAGER_ROSTER_EXPORT_HTTP_TEST_USER"));p.add("spring.datasource.password",()->System.getenv("MANAGER_ROSTER_EXPORT_HTTP_TEST_PASSWORD"));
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
  @Bean static BeanPostProcessor writerProbe(){return new BeanPostProcessor(){@Override public Object postProcessAfterInitialization(Object bean,String name){
   if(!name.equals("managerRosterWorkbookWriter"))return bean;
   var proxy=new ProxyFactory(bean);proxy.setProxyTargetClass(true);proxy.addAdvice((MethodInterceptor)call->{
    assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
    if(probe.equals("generation-failure"))throw new java.io.IOException("injected writer failure");
    if(probe.equals("continuation")&&call.getArguments().length==1){var method=bean.getClass().getDeclaredMethod("write",cn.edu.club.registration.application.ManagerRosterService.ExportSnapshot.class,int.class);method.setAccessible(true);return method.invoke(bean,call.getArguments()[0],3);}
    return call.proceed();});return proxy.getProxy();
  }};}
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

 record Binary(int status,byte[] bytes,HttpHeaders headers){}
 Binary download(Client c,String path)throws Exception {
  var response=c.http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(30)).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
  assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"));return new Binary(response.statusCode(),response.body(),response.headers());
 }
 String exportPath(){return "/api/manager/events/1/registrations/export";}
 org.apache.poi.xssf.usermodel.XSSFWorkbook workbook(Binary b)throws Exception{assertEquals(200,b.status(),()->new String(b.bytes(),StandardCharsets.UTF_8));assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",b.headers().firstValue("Content-Type").orElse(""));assertEquals(b.bytes().length,Long.parseLong(b.headers().firstValue("Content-Length").orElseThrow()));assertTrue(b.headers().firstValue("Content-Disposition").orElse("").startsWith("attachment; filename="));assertTrue(b.headers().firstValue("X-Auth-Context").orElse("").matches("[A-Za-z0-9_-]{43}"));return new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(b.bytes()));}
 void sample(String name,Binary b)throws Exception{var dir=System.getenv("MANAGER_ROSTER_EXPORT_HTTP_SAMPLES");if(dir!=null){Files.createDirectories(Path.of(dir));Files.write(Path.of(dir,name+".xlsx"),b.bytes());}}
 String text(org.apache.poi.ss.usermodel.Sheet sheet,int r,int c){var row=sheet.getRow(r);return row==null||row.getCell(c)==null?"":row.getCell(c).getStringCellValue();}
 String all(org.apache.poi.xssf.usermodel.XSSFWorkbook w){StringBuilder s=new StringBuilder();for(var sh:w)for(var row:sh)for(var c:row){assertNotEquals(org.apache.poi.ss.usermodel.CellType.FORMULA,c.getCellType());assertNull(c.getHyperlink());s.append(c.toString());}assertTrue(w.getExternalLinksTable().isEmpty());return s.toString();}
 @Test void fullDownloadMoreThanPagesHasExactGroupsOrderAndNoWrites()throws Exception{
  for(int i=0;i<50;i++){user(300+i,"STUDENT");current(1000+i,300+i,i<25?"EFFECTIVE":"WAITLISTED",i<25?null:(long)i*3);history(1000+i,1,1,"REGISTER",null,i<25?"EFFECTIVE":"WAITLISTED",null);}
  var c=client(202);var before=snapshot();var response=download(c,exportPath());try(var w=workbook(response)){assertEquals(4,w.getNumberOfSheets());assertEquals(26,w.getSheet("有效名单").getPhysicalNumberOfRows());assertEquals(26,w.getSheet("候补名单").getPhysicalNumberOfRows());assertEquals(51,w.getSheet("报名历史").getPhysicalNumberOfRows());for(int i=0;i<25;i++){assertEquals(""+(1000+i),text(w.getSheet("有效名单"),i+1,0));assertEquals(""+(1025+i),text(w.getSheet("候补名单"),i+1,0));assertEquals(""+(i+1),text(w.getSheet("候补名单"),i+1,5));}var ids=jdbc.queryForList("SELECT history_id FROM registration_history ORDER BY history_id DESC",Long.class);for(int i=0;i<50;i++)assertEquals(ids.get(i).toString(),text(w.getSheet("报名历史"),i+1,0));all(w);}assertEquals(before,snapshot());assertTrue(rrSeen.get());sample("complete",response);
 }
 @Test void emptyAndDangerousUnicodeUtcAndNullsAreLiteralStrings()throws Exception{
  var c=client(202);var empty=download(c,exportPath());try(var w=workbook(empty)){assertEquals(4,w.getNumberOfSheets());assertEquals(1,w.getSheet("报名历史").getPhysicalNumberOfRows());all(w);}sample("empty",empty);
  mixed();jdbc.update("UPDATE app_user SET username=? WHERE user_id=101","=1+1中文😀");jdbc.update("UPDATE app_user SET username=? WHERE user_id=102","+SUM(1,2)");jdbc.update("UPDATE app_user SET username=? WHERE user_id=103","@危险文本");jdbc.update("UPDATE app_user SET username=? WHERE user_id=104","-1+2");var b=download(c,exportPath());try(var w=workbook(b)){assertEquals("=1+1中文😀",text(w.getSheet("有效名单"),1,1));assertEquals("2030-01-01T00:00:00.123Z",text(w.getSheet("有效名单"),1,4));assertEquals("",text(w.getSheet("有效名单"),1,5));assertFalse(all(w).contains("私密"));}sample("dangerous-text",b);
 }
 @Test void realHttpAuthorizationAndInputMatrix()throws Exception{
  mixed();assertEquals(401,download(new Client(),exportPath()).status());for(int id:List.of(101,201))assertEquals(403,download(client(id),exportPath()).status());for(int id:List.of(203,204))assertEquals(404,download(client(id),exportPath()).status());var c=client(202);assertEquals(404,download(c,"/api/manager/events/999/registrations/export").status());for(String q:List.of("?page=0","?view=HISTORY","?clubId=7","?size=1&size=2")){var b=download(c,exportPath()+q);assertEquals(400,b.status());assertEquals("INVALID_ROSTER_EXPORT_INPUT",JSON.readTree(b.bytes()).get("code").asText());assertFalse(b.headers().firstValue("Content-Disposition").isPresent());}for(String id:List.of("0","01","x","9223372036854775808"))assertEquals(400,download(c,"/api/manager/events/"+id+"/registrations/export").status());jdbc.update("UPDATE club_organizer SET club_id=8 WHERE user_id=202");assertEquals(404,download(c,exportPath()).status());jdbc.update("UPDATE club_organizer SET club_id=7 WHERE user_id=202");jdbc.update("UPDATE club SET status='DISABLED' WHERE club_id=7");try(var w=workbook(download(c,exportPath()))){assertEquals(3,w.getSheet("有效名单").getPhysicalNumberOfRows());}revocations.revokeAll(202);assertEquals(401,download(c,exportPath()).status());
 }
 @Test void continuationSheetsUseSameProductionAlgorithmWithoutTruncation()throws Exception{
  mixed();probe="continuation";var b=download(client(202),exportPath());try(var w=workbook(b)){assertNotNull(w.getSheet("报名历史2"));assertNotNull(w.getSheet("报名历史5"));int rows=0;for(var sh:w)if(sh.getSheetName().startsWith("报名历史")){assertTrue(sh.getPhysicalNumberOfRows()<=3);rows+=sh.getPhysicalNumberOfRows()-1;}assertEquals(9,rows);assertEquals(12,w.getSheet("报名历史2").getRow(0).getPhysicalNumberOfCells());all(w);}sample("continuation-test-boundary",b);
 }
 @Test void generationFailureReturnsJsonBeforeAttachmentAndCanRetry()throws Exception{
  mixed();var c=client(202);var before=snapshot();probe="generation-failure";var b=download(c,exportPath());assertEquals(500,b.status());assertEquals("ROSTER_EXPORT_FAILED",JSON.readTree(b.bytes()).get("code").asText());assertFalse(b.headers().firstValue("Content-Disposition").isPresent());assertFalse(new String(b.bytes(),StandardCharsets.UTF_8).contains("injected"));assertEquals(before,snapshot());probe="";try(var w=workbook(download(c,exportPath()))){all(w);}
 }
 @Test void concurrentCommitDoesNotMixExportSnapshotAndNextDownloadSeesNewState()throws Exception{
  mixed();var c=client(202);probe="snapshot";reached=new CountDownLatch(1);release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();try{var future=pool.submit(()->download(c,exportPath()));assertTrue(reached.await(10,TimeUnit.SECONDS));jdbc.update("UPDATE club_event SET title='新标题' WHERE event_id=1");jdbc.update("UPDATE registration_current SET state='CANCELLED' WHERE registration_id=11");release.countDown();var old=future.get(30,TimeUnit.SECONDS);try(var w=workbook(old)){assertEquals("活动1",text(w.getSheet("活动说明"),1,1));assertEquals(3,w.getSheet("有效名单").getPhysicalNumberOfRows());}probe="";try(var w=workbook(download(c,exportPath()))){assertEquals("新标题",text(w.getSheet("活动说明"),1,1));assertEquals(2,w.getSheet("有效名单").getPhysicalNumberOfRows());}}finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
 }
 @Test void realEventCancellationRetainsHistoryAndClosureRetainsCurrent()throws Exception{
  mixed();var manager=client(202);var admin=client(201);var closure=manager.get("/api/manager/events/1/registration-closure").json().get("closureToken").asText();assertEquals(200,manager.send("POST","/api/manager/events/1/registration-closure","{}",closure).status());try(var w=workbook(download(manager,exportPath()))){assertEquals(3,w.getSheet("有效名单").getPhysicalNumberOfRows());assertEquals(3,w.getSheet("候补名单").getPhysicalNumberOfRows());}
  var token=admin.get("/api/admin/event-cancellations/1").json().get("cancellationToken").asText();assertEquals(200,admin.send("POST","/api/admin/event-cancellations/1/cancel","{\"reason\":\"公开取消原因\"}",token).status());var b=download(manager,exportPath());try(var w=workbook(b)){assertEquals(1,w.getSheet("有效名单").getPhysicalNumberOfRows());assertEquals(1,w.getSheet("候补名单").getPhysicalNumberOfRows());String t=all(w);assertTrue(t.contains("EVENT_INVALIDATED"));assertTrue(t.contains("STUDENT_CANCEL"));assertTrue(t.contains("公开取消原因"));assertFalse(t.contains("私密"));assertEquals(14,w.getSheet("报名历史").getPhysicalNumberOfRows());}sample("cancelled",b);
 }
 @Test void outerTransactionRejectedAndLegacyHistoryNotInvented()throws Exception{
  var tx=new org.springframework.transaction.support.TransactionTemplate(Holder.context.getBean(org.springframework.transaction.PlatformTransactionManager.class));tx.execute(s->{assertThrows(IllegalStateException.class,()->rosterService.readExportSnapshot(1));return null;});current(11,101,"EFFECTIVE",null);history(11,1,2,"STUDENT_CANCEL","EFFECTIVE","CANCELLED","私密");jdbc.update("UPDATE club_event SET lifecycle='CANCELLED',public_cancellation_reason='旧取消原因' WHERE event_id=1");try(var w=workbook(download(client(202),exportPath()))){assertEquals(1,w.getSheet("有效名单").getPhysicalNumberOfRows());assertEquals(2,w.getSheet("报名历史").getPhysicalNumberOfRows());assertEquals("",text(w.getSheet("报名历史"),1,9));assertFalse(all(w).contains("私密"));}
 }
}
