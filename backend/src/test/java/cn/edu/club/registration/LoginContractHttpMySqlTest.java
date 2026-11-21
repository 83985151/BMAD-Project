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
@Import(LoginContractHttpMySqlTest.Probes.class)
@DirtiesContext
@EnabledIfEnvironmentVariable(named="MANAGER_ROSTER_EXPORT_HTTP_MYSQL_TEST",matches="true")
class LoginContractHttpMySqlTest {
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
 @Autowired org.springframework.security.core.session.SessionRegistry registry;
 static volatile CountDownLatch waitingCaptured=new CountDownLatch(0);
 static volatile CountDownLatch loginRequested=new CountDownLatch(0);
 @LocalServerPort int port;
 @DynamicPropertySource static void database(DynamicPropertyRegistry p){
  var url=System.getenv("MANAGER_ROSTER_EXPORT_HTTP_TEST_URL");
  if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_manager_roster_export_http_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅新隔离库");
  p.add("spring.datasource.url",()->url);p.add("spring.datasource.username",()->System.getenv("MANAGER_ROSTER_EXPORT_HTTP_TEST_USER"));p.add("spring.datasource.password",()->System.getenv("MANAGER_ROSTER_EXPORT_HTTP_TEST_PASSWORD"));
 }
 static void pause(){reached.countDown();try{assertTrue(release.await(20,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}}
 @TestConfiguration static class Probes {
  @Bean org.springframework.boot.web.servlet.FilterRegistrationBean<jakarta.servlet.Filter> recoveryGate(){
   var bean=new org.springframework.boot.web.servlet.FilterRegistrationBean<jakarta.servlet.Filter>();bean.setOrder(Integer.MIN_VALUE);
   bean.setFilter((req,res,chain)->{var r=(HttpServletRequest)req;if(probe.equals("recover-inside")&&r.getServletPath().equals("/api/auth/csrf"))loginRequested.countDown();if(probe.equals("recover-before-lock")&&r.getServletPath().equals("/api/auth/recover")&&claimed.compareAndSet(false,true))pause();if(probe.equals("attribute-window")||probe.equals("rotation-window")){chain.doFilter(new HttpServletRequestWrapper(r){@Override public HttpSession getSession(boolean create){var value=super.getSession(create);if(probe.equals("attribute-window")&&!create&&java.util.Arrays.stream(Thread.currentThread().getStackTrace()).anyMatch(frame->frame.getClassName().equals("cn.edu.club.security.AuthController")&&frame.getMethodName().equals("recover"))&&claimed.compareAndSet(false,true))pause();return value;}@Override public String changeSessionId(){if(probe.equals("rotation-window")&&claimed.compareAndSet(false,true))pause();return super.changeSessionId();}},res);}else if(probe.startsWith("lifecycle-")&&r.getServletPath().equals("/api/auth/recover")){chain.doFilter(new HttpServletRequestWrapper(r){@Override public HttpSession getSession(boolean create){var value=super.getSession(create);if(!create)waitingCaptured.countDown();return value;}},res);}else chain.doFilter(req,res);});return bean;
  }
  @Bean @Primary Clock testClock(){return Clock.fixed(Instant.parse("2030-01-01T00:00:00.123Z"),ZoneOffset.UTC);}
  @Bean WebMvcConfigurer capture(){return new WebMvcConfigurer(){@Override public void addInterceptors(InterceptorRegistry r){r.addInterceptor(new HandlerInterceptor(){@Override public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler){
   if(req.getServletPath().equals("/api/auth/me")){jakarta.servlet.ServletRequest original=req;while(original instanceof jakarta.servlet.ServletRequestWrapper wrapped)original=wrapped.getRequest();session=((HttpServletRequest)original).getSession(false);}
   if(probe.equals("lifecycle-logout")&&req.getServletPath().equals("/api/auth/logout")&&claimed.compareAndSet(false,true))pause();
   if(probe.equals("recover-inside")&&req.getServletPath().equals("/api/auth/recover")&&claimed.compareAndSet(false,true))pause();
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
  @Bean static BeanPostProcessor expiryPause(){return new BeanPostProcessor(){@Override public Object postProcessAfterInitialization(Object bean,String name){if(!name.equals("sessionRevocationService"))return bean;var proxy=new ProxyFactory(bean);proxy.setProxyTargetClass(true);proxy.addAdvice((MethodInterceptor)call->{if(probe.equals("lifecycle-expired")&&call.getMethod().getName().equals("isExpired")&&claimed.compareAndSet(false,true))pause();Object result=call.proceed();if(probe.equals("write-window")&&call.getMethod().getName().equals("remove")&&claimed.compareAndSet(false,true))pause();return result;});return proxy.getProxy();}};}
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
 @Test void explicitLogoutRevokesSession()throws Exception{var c=client(202);assertEquals(200,c.get("/api/auth/me").status());c.csrf=c.get("/api/auth/csrf").json().get("token").asText();assertEquals(204,c.send("POST","/api/auth/logout",null,null).status());assertEquals(401,c.get("/api/auth/me").status());System.out.println("SESSION_RECOVERY: authenticated -> explicit csrf logout -> protected me 401");}
 @Test void loginPostThenMeContract()throws Exception{var noCsrf=new Client();assertEquals(403,noCsrf.send("POST","/api/auth/login",JSON.writeValueAsString(Map.of("username","roster202","password",PASSWORD)),null).status());var c=new Client();c.csrf=c.get("/api/auth/csrf").json().get("token").asText();var login=c.send("POST","/api/auth/login",JSON.writeValueAsString(Map.of("username","roster202","password",PASSWORD)),null);assertEquals(200,login.status());assertTrue(login.headers().firstValue("X-Auth-Context").orElse("").matches("[A-Za-z0-9_-]{43}"));var me=c.get("/api/auth/me");assertEquals(200,me.status());assertEquals("202",me.json().get("userId").asText());assertTrue(me.headers().firstValue("X-Auth-Context").orElse("").matches("[A-Za-z0-9_-]{43}"));HttpSession beforeRotation=session;String previousContext=me.headers().firstValue("X-Auth-Context").orElseThrow();c.login(202);assertSame(beforeRotation,session);assertFalse(previousContext.equals(c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow()));System.out.println("LOGIN_CONTRACT: POST /api/auth/login 200 X-Auth-Context VALID; GET /api/auth/me 200 X-Auth-Context VALID; same Session");}
 String storedCsrf(HttpSession s){for(String name:Collections.list(s.getAttributeNames())){Object value=s.getAttribute(name);if(value instanceof org.springframework.security.web.csrf.CsrfToken token)return token.getToken();}throw new AssertionError("stored csrf missing");}
 Response recover(Client c,String target)throws Exception{
  var r=c.http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/auth/recover")).header("X-CSRF-TOKEN",c.csrf).header("X-Expected-Auth-Context",target).POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());return new Response(r.statusCode(),r.body().isEmpty()?null:JSON.readTree(r.body()),r.headers());
 }
 @ParameterizedTest @ValueSource(ints={202,203}) void delayedRecoveryCannotRevokeNewLogin(int next)throws Exception{
  var c=client(202);String old=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();
  reached=new CountDownLatch(1);release=new CountDownLatch(1);probe="recover-before-lock";
  var pool=Executors.newSingleThreadExecutor();try{var future=pool.submit(()->recover(c,old));assertTrue(reached.await(5,TimeUnit.SECONDS));c.login(next);String token=storedCsrf(session);var registered=registry.getSessionInformation(session.getId());String context=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();release.countDown();var conflict=future.get(10,TimeUnit.SECONDS);assertEquals(409,conflict.status());assertTrue(conflict.headers().allValues("Set-Cookie").isEmpty());assertEquals(context,c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow());assertTrue(token.equals(storedCsrf(session)), "stored csrf unchanged");assertSame(registered,registry.getSessionInformation(session.getId()));assertFalse(registered.isExpired());System.out.println("ORDER: old recovery paused -> new login committed -> old recovery409; identity csrf cookie preserved");}finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
 }
 @Test void recoveryThenNewLogin()throws Exception{
  var c=client(202);String old=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();
  reached=new CountDownLatch(1);release=new CountDownLatch(1);loginRequested=new CountDownLatch(1);probe="recover-inside";
  var pool=Executors.newFixedThreadPool(2);try{var recovery=pool.submit(()->recover(c,old));assertTrue(reached.await(5,TimeUnit.SECONDS));var newer=pool.submit(()->{c.login(203);return true;});assertTrue(loginRequested.await(5,TimeUnit.SECONDS));release.countDown();assertEquals(204,recovery.get(10,TimeUnit.SECONDS).status());assertTrue(newer.get(10,TimeUnit.SECONDS));assertEquals(409,recover(c,old).status());assertEquals("203",c.get("/api/auth/me").json().get("userId").asText());System.out.println("ORDER: recovery holds Session lock -> new login requested -> release recovery -> new login authenticated");}finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
 }
 @Test void differentSessionCannotRevokeTarget()throws Exception{var a=client(202);var b=client(203);String old=a.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();assertEquals(409,recover(b,old).status());assertEquals(200,a.get("/api/auth/me").status());assertEquals(200,b.get("/api/auth/me").status());}
 @Test void retryConfirmedTargetIsIdempotent()throws Exception{var c=client(202);String target=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();assertEquals(204,recover(c,target).status());assertEquals(401,c.get("/api/auth/me").status());c.csrf=c.get("/api/auth/csrf").json().get("token").asText();assertEquals(204,recover(c,target).status());assertEquals(401,c.get("/api/auth/me").status());System.out.println("RECOVERY_RETRY: same Session retired target204; protected me401");}

 @ParameterizedTest @ValueSource(strings={"logout","expired","container"}) void invalidatedWaiterLifecycle(String mode)throws Exception{
  var c=client(202);String target=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();HttpSession captured=session;
  reached=new CountDownLatch(1);release=new CountDownLatch(1);waitingCaptured=new CountDownLatch(1);probe="lifecycle-"+mode;var pool=Executors.newFixedThreadPool(2);
  try{Future<Response> waiter;
   if(mode.equals("container")){synchronized(captured){waiter=pool.submit(()->recover(c,target));assertTrue(waitingCaptured.await(5,TimeUnit.SECONDS));captured.invalidate();}}
   else {if(mode.equals("expired"))revocations.revokeAll(202);var holder=pool.submit(()->mode.equals("logout")?c.send("POST","/api/auth/logout",null,null):c.get("/api/auth/me"));assertTrue(reached.await(5,TimeUnit.SECONDS));waiter=pool.submit(()->recover(c,target));assertTrue(waitingCaptured.await(5,TimeUnit.SECONDS));release.countDown();assertTrue(Set.of(204,401).contains(holder.get(10,TimeUnit.SECONDS).status()));}
   var conflict=waiter.get(10,TimeUnit.SECONDS);assertEquals(409,conflict.status());assertTrue(conflict.headers().allValues("Set-Cookie").isEmpty());probe="";c.login(203);assertEquals("203",c.get("/api/auth/me").json().get("userId").asText());System.out.println("LIFECYCLE: "+mode+" invalidated captured waiting Session ->409 no Cookie; replacement login intact");
  }finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
 }

 @ParameterizedTest @ValueSource(strings={"attribute-window","rotation-window","write-window"}) void invalidatedAfterReferenceHttp(String window)throws Exception{var c=client(202);String target=c.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();HttpSession raw=session;reached=new CountDownLatch(1);release=new CountDownLatch(1);probe=window;var pool=Executors.newSingleThreadExecutor();try{var pending=pool.submit(()->!window.equals("rotation-window")?recover(c,target):c.send("POST","/api/auth/login",JSON.writeValueAsString(Map.of("username","roster203","password",PASSWORD)),null));assertTrue(reached.await(5,TimeUnit.SECONDS));if(window.equals("write-window"))assertNull(registry.getSessionInformation(raw.getId()));raw.invalidate();release.countDown();var conflict=pending.get(10,TimeUnit.SECONDS);assertEquals(409,conflict.status());assertTrue(conflict.headers().allValues("Set-Cookie").isEmpty());probe="";c.login(203);assertEquals("203",c.get("/api/auth/me").json().get("userId").asText());System.out.println("ACCESS_WINDOW: "+window+" external invalidate after check/reference ->409 noCookie; replacement login valid");}finally{release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}}

}
