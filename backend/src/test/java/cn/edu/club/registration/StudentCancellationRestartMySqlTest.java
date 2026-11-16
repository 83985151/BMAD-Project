package cn.edu.club.registration;
import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;
@EnabledIfEnvironmentVariable(named="STUDENT_CANCELLATION_HTTP_MYSQL_TEST",matches="true")
class StudentCancellationRestartMySqlTest {
 static final ObjectMapper JSON=new ObjectMapper();
 static final String PASSWORD=UUID.randomUUID().toString();
 int port; JdbcTemplate jdbc; Process process;
 Process start(int run)throws Exception {
  Path log=Path.of("target/restart-boot-"+run+".log").toAbsolutePath();
  var pb=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java.exe").toString(),"-jar",Path.of("target/club-event-api-0.1.0-SNAPSHOT.jar").toAbsolutePath().toString(),"--server.port=0");
  pb.environment().put("DB_URL",System.getenv("STUDENT_CANCELLATION_HTTP_TEST_URL"));
  pb.environment().put("DB_USERNAME",System.getenv("STUDENT_CANCELLATION_HTTP_TEST_USER"));
  pb.environment().put("DB_PASSWORD",System.getenv("STUDENT_CANCELLATION_HTTP_TEST_PASSWORD"));
  process=pb.redirectErrorStream(true).redirectOutput(log.toFile()).start();
  for(int i=0;i<240;i++){assertTrue(process.isAlive(),"Boot exited; see target restart log");String text=Files.readString(log);var m=java.util.regex.Pattern.compile("Tomcat started on port ([0-9]+)").matcher(text);if(m.find()){port=Integer.parseInt(m.group(1));return process;}Thread.sleep(250);}
  throw new AssertionError("Boot startup timeout");
 }
 void stop()throws Exception {if(process!=null){process.destroy();if(!process.waitFor(20,TimeUnit.SECONDS)){process.destroyForcibly();assertTrue(process.waitFor(10,TimeUnit.SECONDS));}assertFalse(process.isAlive());for(int i=0;i<40;i++){try(var s=new Socket()){s.connect(new InetSocketAddress("127.0.0.1",port),100);}catch(java.io.IOException closed){return;}Thread.sleep(100);}fail("Owned Boot port still open");}}
 @Test void persistedCancellationSurvivesActualBootRestart()throws Exception {
  try {
   start(1);long firstPid=process.pid();
   jdbc=new JdbcTemplate(new DriverManagerDataSource(System.getenv("STUDENT_CANCELLATION_HTTP_TEST_URL"),System.getenv("STUDENT_CANCELLATION_HTTP_TEST_USER"),System.getenv("STUDENT_CANCELLATION_HTTP_TEST_PASSWORD")));
   assertEquals(10,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=true AND version IS NOT NULL",Integer.class));
   jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (101,'s32101',?,'STUDENT')",new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(PASSWORD));
   jdbc.update("INSERT INTO club(club_id,name) VALUES (7,'重启测试')");
   jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,title,content,location,starts_at,deadline,capacity,created_at) VALUES (1,7,'PUBLISHED','重启活动','内容','教室','2099-01-03','2099-01-02',2,'2026-01-01')");
   var a=client(101);String marker=a.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow();
   assertEquals(201,a.send("POST","/api/events/1/registrations","{\"requestId\":\"join\",\"expectedState\":\"ABSENT\"}",null).status());
   String body="{\"requestId\":\"restart\",\"expectedRound\":\"1\",\"expectedVersion\":\"1\"}";
   var first=a.send("POST","/api/events/1/registrations/cancel",body,null);assertEquals(200,first.status());assertEquals("REGISTRATION_CANCELLED",first.json().get("code").asText());
   var before=snapshot();var receipt=data(first).get("requestResult");stop();start(2);assertNotEquals(firstPid,process.pid());
   var b=client(101);assertNotEquals(marker,b.get("/api/auth/me").headers().firstValue("X-Auth-Context").orElseThrow());
   var retry=b.send("POST","/api/events/1/registrations/cancel",body,null);assertEquals(200,retry.status());assertEquals("CANCELLATION_CONFIRMED",retry.json().get("code").asText());assertEquals(receipt,data(retry).get("requestResult"));assertEquals(before,snapshot());
   Files.writeString(Path.of("target/restart-proof.txt"),"firstPid="+firstPid+" secondPid="+process.pid()+"; persisted receipt identical; eight business tables unchanged; authentication marker renewed\n");
  } finally {stop();}
 }    record Response(int status,JsonNode json,HttpHeaders headers){}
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
    List<Map<String,Object>> snapshot(){var all=new ArrayList<Map<String,Object>>();for(String t:List.of("registration_cancellation_request","registration_current","registration_history","registration_request","registration_queue","club_event","event_cancellation_history","event_review_history"))for(var row:jdbc.queryForList("SELECT * FROM "+t+" ORDER BY 1,2")){var copy=new LinkedHashMap<String,Object>();copy.put("table",t);row.forEach((k,v)->copy.put(k,v instanceof byte[] bytes?HexFormat.of().formatHex(bytes):v));all.add(copy);}return all;}
}
