package cn.edu.club.registration;

import cn.edu.club.registration.application.RegistrationView;
import cn.edu.club.registration.persistence.RegistrationViewRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import static org.junit.jupiter.api.Assertions.*;

/** 真随机HTTP端口、数据库Principal、Cookie Session、CSRF及完整迁移；不mock身份或业务。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(RegistrationReapplyHttpMySqlTest.Probes.class)
@DirtiesContext
@EnabledIfEnvironmentVariable(named = "REGISTRATION_REAPPLY_HTTP_MYSQL_TEST", matches = "true")
class RegistrationReapplyHttpMySqlTest {
    static final ObjectMapper JSON = new ObjectMapper();
    static final Instant NOW = Instant.parse("2030-01-01T00:00:00.123Z");
    static final String PASSWORD = UUID.randomUUID().toString();
    static final String HASH = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(PASSWORD);
    static final AtomicBoolean FAIL_PROJECTION = new AtomicBoolean();
    static final AtomicBoolean SAW_UNCOMMITTED_WRITE = new AtomicBoolean();
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.context.ApplicationContext context;

    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        String url = System.getenv("REGISTRATION_REAPPLY_HTTP_TEST_URL");
        if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_registration_reapply_http_[0-9a-f]{12}\\?.*"))
            throw new IllegalArgumentException("只允许随机全新隔离测试库");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("REGISTRATION_REAPPLY_HTTP_TEST_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("REGISTRATION_REAPPLY_HTTP_TEST_PASSWORD"));
    }
    @TestConfiguration static class Probes {
        @Bean @Primary Clock testClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
        @Bean @Primary RegistrationViewRepository projectionProbe(JdbcTemplate jdbc) {
            return new RegistrationViewRepository(jdbc) {
                @Override public Optional<RegistrationView> find(long userId, long eventId) {
                    var view = super.find(userId, eventId);
                    if (FAIL_PROJECTION.get()) {
                        jdbc.execute((ConnectionCallback<Void>) connection -> {
                            assertFalse(connection.getAutoCommit());
                            assertEquals(java.sql.Connection.TRANSACTION_READ_COMMITTED, connection.getTransactionIsolation());
                            return null;
                        });
                        assertTrue(view.isPresent());
                        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE user_id=? AND event_id=?", Integer.class, userId, eventId));
                        SAW_UNCOMMITTED_WRITE.set(true);
                        throw new IllegalStateException("仅测试：真实投影完成后注入失败");
                    }
                    return view;
                }
            };
        }
    }

    @BeforeEach void seed() {
        FAIL_PROJECTION.set(false); SAW_UNCOMMITTED_WRITE.set(false);
        for (String table : List.of("registration_request", "registration_history", "registration_current", "registration_queue",
                "event_cancellation_history", "event_review_history", "club_event", "club_organizer", "club", "app_user")) jdbc.update("DELETE FROM " + table);
        for (int i = 101; i <= 104; i++) user(i, "STUDENT");
        user(201, "ADMIN"); user(202, "CLUB_MANAGER");
        jdbc.update("INSERT INTO club(club_id,name) VALUES (7,'HTTP隔离社团')");
        jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity) VALUES (1,7,'PUBLISHED','2030-01-02',1)");
        assertEquals(9, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=true AND version IS NOT NULL", Integer.class));
        assertEquals("9", jdbc.queryForObject("SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history", String.class));
        assertEquals(List.of("1","2","3","4","5","6","7","8","9"), jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success=true AND version IS NOT NULL ORDER BY installed_rank",String.class));
        assertEquals(1,context.getBeansOfType(cn.edu.club.event.RegistrationCapacitySupport.class).size());
        assertEquals(1,context.getBeansOfType(cn.edu.club.event.EventCancellationRegistrationPort.class).size());
    }
    void user(long id, String role) {
        jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (?,?,?,?)", id, "http" + id, HASH, role);
    }
    record Response(int status, JsonNode json, HttpHeaders headers) {}
    class Client {
        final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
            .connectTimeout(Duration.ofSeconds(5)).build();
        String csrf;
        Response send(String method, String path, String body, String token, String contentType) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(15));
            if (token != null) request.header("X-CSRF-TOKEN", token);
            if (contentType != null) request.header("Content-Type", contentType);
            request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (path.matches("/api/events/[^/]+/registrations(?:/me)?(?:\\?.*)?"))
                assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
            return new Response(response.statusCode(), response.body().isEmpty() ? null : JSON.readTree(response.body()), response.headers());
        }
        Response get(String path) throws Exception { return send("GET", path, null, null, null); }
        Response post(String body) throws Exception { return send("POST", "/api/events/1/registrations", body, csrf, "application/json"); }
        void token() throws Exception { csrf = get("/api/auth/csrf").json().get("token").asText(); }
        void login(long user) throws Exception {
            token();
            var response = send("POST", "/api/auth/login", JSON.writeValueAsString(Map.of("username", "http" + user, "password", PASSWORD)), csrf, "application/json");
            assertEquals(200, response.status());
            assertEquals(Long.toString(user), get("/api/auth/me").json().get("userId").asText());
            token(); // 登录轮换Session并清除旧CSRF，使用新Session取得的新token。
        }
        int discardPost(String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/events/1/registrations"))
                .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json").header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
    Client student(long id) throws Exception { var c = new Client(); c.login(id); return c; }
    static String first(String id) { return "{\"requestId\":\"" + id + "\",\"expectedState\":\"ABSENT\"}"; }
    static void expect(Response r, int status, String code) {
        assertEquals(status, r.status()); assertEquals(code, r.json().get("code").asText());
    }
    static JsonNode data(Response r) { return r.json().get("data"); }
    List<Map<String, Object>> snapshot() {
        var result = new ArrayList<Map<String, Object>>();
        for (String table : List.of("registration_current", "registration_history", "registration_request", "registration_queue")) {
            for (var row : jdbc.queryForList("SELECT * FROM " + table + " ORDER BY 1,2")) {
                var copy = new LinkedHashMap<String, Object>(); copy.put("table", table);
                row.forEach((k, v) -> copy.put(k, v instanceof byte[] b ? HexFormat.of().formatHex(b) : v)); result.add(copy);
            }
        }
        return result;
    }
    void count(int registrations, long queue) {
        for (String table : List.of("registration_current", "registration_history", "registration_request"))
            assertEquals(registrations, jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class));
        assertEquals(queue, jdbc.queryForObject("SELECT COALESCE(MAX(last_seq),0) FROM registration_queue", Long.class));
    }

    static String reapply(String id,String round,String version){return "{\"requestId\":\""+id+"\",\"expectedState\":\"CANCELLED\",\"expectedRound\":\""+round+"\",\"expectedVersion\":\""+version+"\"}";}
    void cancelled(long user){jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=version_no+1 WHERE user_id=?",user);jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq) SELECT registration_id,round_no,version_no,'STUDENT_CANCEL','EFFECTIVE','CANCELLED',registered_at,user_id,wait_seq FROM registration_current WHERE user_id=?",user);}
    @Test void realSessionEffectiveReapplyRefreshesOwnResult()throws Exception{var c=student(101);var first=c.post(first("first"));expect(first,201,"REGISTRATION_CREATED");cancelled(101);var r=c.post(reapply("again","1","2"));expect(r,201,"REGISTRATION_CREATED");assertEquals(data(first).get("registrationId"),data(r).get("registrationId"));assertEquals("2",data(r).get("round").asText());assertEquals("3",data(r).get("version").asText());assertEquals(data(r),data(c.get("/api/events/1/registrations/me")));var before=snapshot();expect(c.post(reapply("again","1","2")),200,"REGISTRATION_EXISTS");assertEquals(before,snapshot());assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request",Integer.class));assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));}
    @Test void fullReapplyQueuesBehindCurrentWaiter()throws Exception{var a=student(101);var b=student(102);var c=student(103);expect(a.post(first("old")),201,"REGISTRATION_CREATED");cancelled(101);expect(b.post(first("seat")),201,"REGISTRATION_CREATED");expect(c.post(first("wait")),201,"REGISTRATION_CREATED");var r=a.post(reapply("tail","1","2"));expect(r,201,"REGISTRATION_CREATED");assertEquals("WAITLISTED",data(r).get("participationState").asText());assertEquals(2,data(r).get("waitlistPosition").asInt());assertEquals(data(r),data(a.get("/api/events/1/registrations/me")));}
    @Test void staleAndMismatchCannotChangeLaterRound()throws Exception{var c=student(101);c.post(first("round1"));cancelled(101);expect(c.post(reapply("round2","1","2")),201,"REGISTRATION_CREATED");cancelled(101);expect(c.post(reapply("round3","2","4")),201,"REGISTRATION_CREATED");var before=snapshot();for(String body:List.of(reapply("round2","1","2"),reapply("unknown","1","2"),first("round3"))){assertEquals(409,c.post(body).status());assertEquals(before,snapshot());}}
    @ParameterizedTest @ValueSource(strings={"closed","deadline","disabled","cancelled"}) void reapplyEligibilityRefusesWithoutWrite(String gate)throws Exception{var c=student(101);c.post(first("old"));cancelled(101);switch(gate){case "closed"->jdbc.update("UPDATE club_event SET registration_closed=TRUE");case "deadline"->jdbc.update("UPDATE club_event SET deadline='2030-01-01'");case "disabled"->jdbc.update("UPDATE club SET status='DISABLED'");case "cancelled"->jdbc.update("UPDATE club_event SET lifecycle='CANCELLED'");}var before=snapshot();assertEquals(409,c.post(reapply("blocked","1","2")).status());assertEquals(before,snapshot());}
    @Test void projectionFailureRollsBackReapply()throws Exception{var c=student(101);c.post(first("first"));cancelled(101);var before=snapshot();FAIL_PROJECTION.set(true);assertEquals(500,c.post(reapply("rollback","1","2")).status());assertTrue(SAW_UNCOMMITTED_WRITE.get());assertEquals(before,snapshot());FAIL_PROJECTION.set(false);expect(c.post(reapply("rollback","1","2")),201,"REGISTRATION_CREATED");}
    @Test void sameRequestConcurrentOnlyOneReapply()throws Exception{var a=student(101);var b=student(101);a.post(first("old"));cancelled(101);var pool=Executors.newFixedThreadPool(2);try{var gate=new CountDownLatch(1);var x=pool.submit(()->{gate.await();return a.post(reapply("same","1","2"));});var y=pool.submit(()->{gate.await();return b.post(reapply("same","1","2"));});gate.countDown();var responses=List.of(x.get(15,TimeUnit.SECONDS),y.get(15,TimeUnit.SECONDS));assertEquals(Set.of(200,201),responses.stream().map(Response::status).collect(java.util.stream.Collectors.toSet()));assertEquals(data(responses.get(0)),data(responses.get(1)));assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM registration_request",Integer.class));}finally{pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}}
    @Test void identityCsrfAndStrictReapplyInput()throws Exception{var a=student(101);a.post(first("old"));cancelled(101);var before=snapshot();assertEquals(403,a.send("POST","/api/events/1/registrations",reapply("csrf","1","2"),null,"application/json").status());for(String body:List.of(reapply("x","01","2"),reapply("x","1","0"),reapply("x","1","2").replace("\"expectedVersion\":\"2\"","\"expectedVersion\":2"),reapply("x","1","2").replace("}",",\"studentId\":102}"))){assertEquals(400,a.post(body).status());assertEquals(before,snapshot());}var other=student(102);assertTrue(data(other.get("/api/events/1/registrations/me")).isNull());}
}
