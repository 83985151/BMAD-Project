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
@Import(RegistrationHttpMySqlTest.Probes.class)
@DirtiesContext
@EnabledIfEnvironmentVariable(named = "REGISTRATION_HTTP_MYSQL_TEST", matches = "true")
class RegistrationHttpMySqlTest {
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
        String url = System.getenv("REGISTRATION_HTTP_TEST_URL");
        if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/c_registration_http_[0-9a-f]{12}\\?.*"))
            throw new IllegalArgumentException("只允许随机全新隔离测试库");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("REGISTRATION_HTTP_TEST_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("REGISTRATION_HTTP_TEST_PASSWORD"));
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
                        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM registration_request WHERE user_id=? AND event_id=?", Integer.class, userId, eventId));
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
        assertEquals(12, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=true AND version IS NOT NULL", Integer.class));
        assertEquals("12", jdbc.queryForObject("SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history", String.class));
        assertEquals(List.of("1","2","3","4","5","6","7","8","9","10","11","12"), jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success=true AND version IS NOT NULL ORDER BY installed_rank",String.class));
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

    @Test void registrationOpensAtTheConfiguredServerMillisecond() throws Exception {
        var client = student(101);
        jdbc.update("UPDATE club_event SET registration_starts_at='2030-01-01 00:00:00.124' WHERE event_id=1");
        expect(client.post(first("before-opening")), 409, "REGISTRATION_NOT_STARTED");
        count(0, 0);

        jdbc.update("UPDATE club_event SET registration_starts_at='2030-01-01 00:00:00.123' WHERE event_id=1");
        expect(client.post(first("at-opening")), 201, "REGISTRATION_CREATED");
        count(1, 0);
    }

    @Test void realLoginEffectiveAndOwnQueryHavePublicContract() throws Exception {
        var c = student(101); var r = c.post(first("effective")); expect(r, 201, "REGISTRATION_CREATED");
        assertEquals("/api/events/1/registrations/me", r.headers().firstValue("Location").orElseThrow());
        var v = data(r); assertEquals("EFFECTIVE", v.get("participationState").asText());
        assertEquals("2030-01-01T00:00:00.123Z", v.get("registeredAt").asText());
        assertTrue(v.get("waitlistPosition").isNull()); assertTrue(v.get("publicCancellationReason").isNull());
        for (String key : List.of("registrationId", "eventId", "round", "version")) assertTrue(v.get(key).isTextual());
        assertEquals(Set.of("registrationId", "eventId", "round", "version", "participationState", "registeredAt", "waitlistPosition", "publicCancellationReason"), JSON.convertValue(v, Map.class).keySet());
        assertEquals(101L, jdbc.queryForObject("SELECT user_id FROM registration_current", Long.class));
        var get = c.get("/api/events/1/registrations/me"); expect(get, 200, "REGISTRATION_CURRENT"); assertEquals(v, data(get)); count(1, 0);
        System.out.println("HTTP_REAL_LOGIN_EFFECTIVE publicResult=" + r.json() + " snapshot=" + snapshot());
    }
    @Test void fullWaitlistUsesOnlyCurrentWaitersAndNotPersistentKey() throws Exception {
        var a = student(101); var b = student(102); var c = student(103); var d = student(104);
        expect(a.post(first("occupier")), 201, "REGISTRATION_CREATED");
        expect(b.post(first("old-waiter")), 201, "REGISTRATION_CREATED");
        // 仅夹具构造已取消当前记录，不实现取消接口；其历史及持久键仍保留。
        jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=2 WHERE user_id=102");
        var wait = c.post(first("second-key")); expect(wait, 201, "REGISTRATION_CREATED");
        assertEquals("WAITLISTED", data(wait).get("participationState").asText()); assertEquals(1, data(wait).get("waitlistPosition").asInt());
        assertEquals(2L, jdbc.queryForObject("SELECT wait_seq FROM registration_current WHERE user_id=103", Long.class));
        assertEquals(2, data(d.post(first("third-key"))).get("waitlistPosition").asInt());
        assertEquals(1, data(c.get("/api/events/1/registrations/me")).get("waitlistPosition").asInt()); count(4, 3);
        System.out.println("HTTP_WAITLIST_GAP visiblePosition=1 persistentKey=2 snapshot=" + snapshot());
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void sameOrDifferentRequestLegalDuplicateIsReadOnly(boolean different) throws Exception {
        var c = student(101); var original = c.post(first("original")); var before = snapshot();
        var repeated = c.post(first(different ? "other" : "original")); expect(repeated, 200, "REGISTRATION_EXISTS");
        assertEquals(data(original), data(repeated)); assertEquals(before, snapshot());
    }
    static Stream<String> malformed() {
        String good = first("strict");
        return Stream.of("", "{}", "{\"requestId\":\"k\"}", "{\"expectedState\":\"ABSENT\"}",
            "{\"requestId\":\"k\",\"expectedState\":\"ABSENT\",\"userId\":102}",
            "{\"requestId\":\"k\",\"requestId\":\"k\",\"expectedState\":\"ABSENT\"}",
            "{\"requestId\":1,\"expectedState\":\"ABSENT\"}", "{\"requestId\":null,\"expectedState\":\"ABSENT\"}",
            "{\"requestId\":\"k\",\"expectedState\":\"CANCELLED\"}", "[]", "null",
            good + "{}", good + "[]", good + "true", good + "junk", good + "!", 
            "{\"requestId\":\" \",\"expectedState\":\"ABSENT\"}",
            "{\"requestId\":\"\\uD800\",\"expectedState\":\"ABSENT\"}");
    }
    @ParameterizedTest @MethodSource("malformed")
    void strictJsonRejectsWholeInvalidDocumentBeforeWriting(String body) throws Exception {
        var c = student(101); var before = snapshot(); var r = c.post(body);
        expect(r, 400, "INVALID_REGISTRATION_INPUT"); assertTrue(data(r).isNull()); assertEquals(before, snapshot());
    }
    @Test void validJsonTrailingWhitespaceIsAcceptedAndQueryIdentityIsRejected() throws Exception {
        var c = student(101); expect(c.post(first("space") + " \r\n\t"), 201, "REGISTRATION_CREATED"); var before = snapshot();
        expect(c.send("POST", "/api/events/1/registrations?studentId=102", first("forged"), c.csrf, "application/json"), 400, "INVALID_REGISTRATION_INPUT");
        expect(c.get("/api/events/1/registrations/me?userId=102"), 400, "INVALID_REGISTRATION_INPUT");
        assertEquals(before, snapshot());
    }
    @Test void anonymousAndWrongRolesCannotUseRegistration() throws Exception {
        var guest = new Client(); expect(guest.get("/api/events/1/registrations/me"), 401, "AUTH_REQUIRED");
        guest.token(); expect(guest.post(first("guest")), 401, "AUTH_REQUIRED");
        for (int id : List.of(201, 202)) { var c = student(id); expect(c.post(first("wrong-role")), 403, "ACCESS_DENIED"); expect(c.get("/api/events/1/registrations/me"), 403, "ACCESS_DENIED"); }
        assertTrue(snapshot().isEmpty());
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void missingOrWrongCsrfCannotWrite(boolean wrong) throws Exception {
        var c = student(101); expect(c.send("POST", "/api/events/1/registrations", first("csrf"), wrong ? "wrong" : null, "application/json"), 403, "ACCESS_DENIED");
        assertTrue(snapshot().isEmpty());
    }
    @ParameterizedTest @CsvSource({"closed,REGISTRATION_CLOSED", "equal,DEADLINE_REACHED", "after,DEADLINE_REACHED", "disabled,CLUB_DISABLED"})
    void restrictionsRejectNewButPreserveLegalRepeatAndRead(String restriction, String code) throws Exception {
        var a = student(101); var b = student(102); var original = a.post(first("original"));
        switch (restriction) {
            case "closed" -> jdbc.update("UPDATE club_event SET registration_closed=true");
            case "equal" -> jdbc.update("UPDATE club_event SET deadline='2030-01-01 00:00:00.123'");
            case "after" -> jdbc.update("UPDATE club_event SET deadline='2030-01-01 00:00:00.122'");
            case "disabled" -> jdbc.update("UPDATE club SET status='DISABLED'");
        }
        var before = snapshot(); expect(b.post(first("blocked")), 409, code);
        var repeated = a.post(first("original")); expect(repeated, 200, "REGISTRATION_EXISTS"); assertEquals(data(original), data(repeated));
        expect(a.get("/api/events/1/registrations/me"), 200, "REGISTRATION_CURRENT"); assertEquals(before, snapshot());
    }
    @Test void ownQueryCannotLeakOtherStudentOrActivityExistence() throws Exception {
        var a = student(101); var b = student(102); a.post(first("only-a")); var before = snapshot();
        var absent = b.get("/api/events/1/registrations/me"); var unknown = b.get("/api/events/999/registrations/me");
        expect(absent, 200, "REGISTRATION_ABSENT"); assertEquals(absent.json(), unknown.json()); assertTrue(data(absent).isNull());
        assertEquals(before, snapshot()); expect(b.get("/api/events/0/registrations/me"), 400, "INVALID_REGISTRATION_INPUT");
    }
    @Test void discardedResponseThenQueryAndOriginalRetryConfirmOneCreation() throws Exception {
        var c = student(101); assertEquals(201, c.discardPost(first("lost-response")));
        var current = c.get("/api/events/1/registrations/me"); expect(current, 200, "REGISTRATION_CURRENT");
        var before = snapshot(); var repeat = c.post(first("lost-response")); expect(repeat, 200, "REGISTRATION_EXISTS");
        assertEquals(data(current), data(repeat)); assertEquals(before, snapshot()); count(1, 0);
        c.login(101); expect(c.post(first("lost-response")), 200, "REGISTRATION_EXISTS"); assertEquals(before, snapshot());
        System.out.println("HTTP_RESPONSE_DISCARDED recovered=" + current.json() + " retry=" + repeat.json() + " snapshot=" + snapshot());
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void firstProjectionFailureRollsBackAllTables(boolean waiting) throws Exception {
        if (waiting) student(101).post(first("occupier"));
        var c = student(102); var before = snapshot(); FAIL_PROJECTION.set(true);
        try { expect(c.post(first("projection-fail")), 500, "INTERNAL_ERROR"); }
        finally { FAIL_PROJECTION.set(false); }
        assertTrue(SAW_UNCOMMITTED_WRITE.get()); assertEquals(before, snapshot());
        var recovered = c.post(first("projection-fail")); expect(recovered, 201, "REGISTRATION_CREATED");
        count(waiting ? 2 : 1, waiting ? 1 : 0);
        System.out.println("HTTP_PROJECTION_ROLLBACK waiting=" + waiting + " beforeUnchanged=true recovered=" + recovered.json());
    }
    @Test void cancelledActivityProjectsInvalidationWithoutRestoringOrWriting() throws Exception {
        var a = student(101); var b = student(102); a.post(first("original"));
        jdbc.update("UPDATE club_event SET lifecycle='CANCELLED',public_cancellation_reason='公开取消原因'"); var before = snapshot();
        var read = a.get("/api/events/1/registrations/me"); expect(read, 200, "REGISTRATION_CURRENT");
        assertEquals("EVENT_INVALIDATED", data(read).get("participationState").asText()); assertEquals("公开取消原因", data(read).get("publicCancellationReason").asText());
        assertTrue(data(read).get("waitlistPosition").isNull());
        var repeat = a.post(first("original")); expect(repeat, 409, "EVENT_CANCELLED"); assertEquals(data(read), data(repeat));
        var fresh = b.post(first("cancelled")); expect(fresh, 409, "EVENT_CANCELLED"); assertTrue(data(fresh).isNull()); assertEquals(before, snapshot());
    }
    @ParameterizedTest @CsvSource({"PENDING_REVIEW,409,EVENT_NOT_OPEN", "REJECTED,409,EVENT_NOT_OPEN", "DRAFT,500,INTERNAL_ERROR", "published,500,INTERNAL_ERROR"})
    void lifecycleErrorsAreMappedWithoutWrites(String state, int status, String code) throws Exception {
        jdbc.update("UPDATE club_event SET lifecycle=?", state); var c = student(101); expect(c.post(first("lifecycle")), status, code); assertTrue(snapshot().isEmpty());
    }
    @Test void expiredFirstRequestAndCombinedConflictsCannotReapply() throws Exception {
        var c = student(101); c.post(first("old"));
        jdbc.update("UPDATE registration_current SET state='CANCELLED',version_no=2");
        var before = snapshot(); expect(c.post(first("old")), 409, "REQUEST_EXPIRED");
        jdbc.update("UPDATE club_event SET registration_closed=true");
        var conflict = c.post(first("unseen-old")); expect(conflict, 409, "REGISTRATION_CONFLICT");
        assertEquals(List.of("REQUEST_EXPIRED", "REGISTRATION_CLOSED"), JSON.convertValue(conflict.json().get("conflicts"), List.class));
        assertEquals(before, snapshot());
    }
    @Test void nonJsonAndInvalidPathDoNotBecomeBusinessWrites() throws Exception {
        var c = student(101); expect(c.send("POST", "/api/events/1/registrations", first("text"), c.csrf, "text/plain"), 415, "UNSUPPORTED_MEDIA_TYPE");
        expect(c.send("POST", "/api/events/999/registrations", first("missing"), c.csrf, "application/json"), 404, "RESOURCE_NOT_FOUND");
        expect(c.send("POST", "/api/events/9223372036854775808/registrations", first("overflow"), c.csrf, "application/json"), 400, "INVALID_REGISTRATION_INPUT"); assertTrue(snapshot().isEmpty());
    }
    @Test void twoHttpStudentsCompeteForLastPlace() throws Exception {
        var a = student(101); var b = student(102); var gate = new CountDownLatch(1); var pool = Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> { assertTrue(gate.await(5, TimeUnit.SECONDS)); return a.post(first("race-a")); });
            var two = pool.submit(() -> { assertTrue(gate.await(5, TimeUnit.SECONDS)); return b.post(first("race-b")); }); gate.countDown();
            var results = List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
            for (var r : results) expect(r, 201, "REGISTRATION_CREATED");
            assertEquals(Set.of("EFFECTIVE", "WAITLISTED"), new HashSet<>(results.stream().map(r -> data(r).get("participationState").asText()).toList()));
            count(2, 1); assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM registration_current WHERE state='EFFECTIVE'", Integer.class));
            System.out.println("HTTP_LAST_PLACE results=" + results.stream().map(Response::json).toList() + " snapshot=" + snapshot());
        } finally { pool.shutdownNow(); assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS)); }
    }
}
