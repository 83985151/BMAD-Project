package cn.edu.club.event;

import cn.edu.club.security.*;
import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.club.event.EventCancellationProductionMySqlTest.*;

/** 仅运行R03/R04；复用C的隔离配置与夹具，不继承或重跑其六项测试。 */
@EnabledIfEnvironmentVariable(named="C_CANCELLATION_MYSQL_TEST", matches="true")
class EventCancellationCapacityRaceMySqlTest {
    private final EventCancellationProductionMySqlTest fixture = new EventCancellationProductionMySqlTest();
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final String REASON = "容量与取消竞争，公开原因😀";
    private long managerId;
    private EventCapacityService capacity;

    @BeforeAll static void start() {
        EventCancellationProductionMySqlTest.setup();
        context.registerBean("raceCapacity", EventCapacityService.class, () -> new EventCapacityService(
            events, context.getBean(cn.edu.club.club.ClubService.class), context.getBean(AccessAuthorizer.class),
            context.getBean(cn.edu.club.time.BusinessTime.class),
            List.of(context.getBean(cn.edu.club.registration.application.RegistrationCapacityService.class))));
    }
    @AfterAll static void stopContext() { EventCancellationProductionMySqlTest.close(); }
    @BeforeEach void prepare() {
        fixture.reset();
        jdbc.update("UPDATE club SET status='ACTIVE' WHERE club_id=?", clubId);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT 'race_manager',password_hash,'CLUB_MANAGER' FROM app_user WHERE user_id=?", adminId);
        managerId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='race_manager'", Long.class);
        jdbc.update("INSERT INTO club_organizer(user_id,club_id) VALUES (?,?)", managerId, clubId);
        capacity = context.getBean("raceCapacity", EventCapacityService.class);
    }
    private <T> T manager(Supplier<T> action) {
        var prior = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var user = new AuthenticatedUser(managerId, "race_manager", "", UserRole.CLUB_MANAGER, AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        try { return action.get(); }
        finally { org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(prior); }
    }
    private long mixed() {
        long id = fixture.event();
        fixture.seed(id);
        jdbc.update("UPDATE club_event SET deadline='2031-01-01',starts_at='2031-01-02',capacity=2,registration_closed=FALSE WHERE event_id=?", id);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT 'already_invalidated',password_hash,'STUDENT' FROM app_user WHERE user_id=?", adminId);
        jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) SELECT ?,user_id,3,7,'EVENT_INVALIDATED','2030-01-01',41 FROM app_user WHERE username='already_invalidated'", id);
        jdbc.update("UPDATE registration_current SET round_no=3,version_no=7 WHERE event_id=?", id);
        jdbc.update("UPDATE registration_current SET wait_seq=8 WHERE event_id=? AND state='PROMOTED'", id);
        jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST('old-invalidated' AS BINARY),'FIRST','ABSENT',registration_id,1,registered_at FROM registration_current WHERE event_id=? AND state='EVENT_INVALIDATED'", id);
        jdbc.update("INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST(CONCAT('round3-',registration_id) AS BINARY),'REAPPLY','CANCELLED',1,2,registration_id,3,registered_at FROM registration_current WHERE event_id=?", id);
        jdbc.update("""
            INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,
              occurred_at,operator_user_id,wait_seq,reason,executor_type,trigger_source)
            SELECT registration_id,round_no,version_no,
              CASE state WHEN 'PROMOTED' THEN 'PROMOTE' WHEN 'CANCELLED' THEN 'STUDENT_CANCEL'
                WHEN 'EVENT_INVALIDATED' THEN 'EVENT_CANCEL' ELSE 'REAPPLY' END,
              CASE state WHEN 'PROMOTED' THEN 'WAITLISTED' WHEN 'CANCELLED' THEN 'EFFECTIVE'
                WHEN 'EVENT_INVALIDATED' THEN 'EFFECTIVE' ELSE 'CANCELLED' END,
              state,registered_at,CASE state WHEN 'PROMOTED' THEN ? WHEN 'EVENT_INVALIDATED' THEN ? ELSE user_id END,
              wait_seq,'original fixture history',IF(state='PROMOTED','SYSTEM',NULL),
              IF(state='PROMOTED','CAPACITY_INCREASE',NULL)
            FROM registration_current WHERE event_id=?
            """, managerId, adminId, id);
        return id;
    }
    private Map<String, List<Map<String, Object>>> snapshot() {
        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        for (String table : List.of("club_event", "event_review_history", "event_cancellation_history",
                "registration_current", "registration_history", "registration_queue"))
            result.put(table, jdbc.queryForList("SELECT * FROM " + table + " ORDER BY 1"));
        result.put("registration_request", fixture.requests()); // 包含所有字段及HEX二进制请求标识。
        return result;
    }
    private static long number(Map<String, Object> row, String field) { return ((Number) row.get(field)).longValue(); }
    private static Map<String, Object> byId(List<Map<String, Object>> rows, String field, long id) {
        var found = rows.stream().filter(r -> number(r, field) == id).toList();
        assertEquals(1, found.size(), field + "=" + id);
        return found.get(0);
    }
    private static List<Map<String, Object>> added(List<Map<String, Object>> before, List<Map<String, Object>> after) {
        Set<Long> ids = new HashSet<>(); before.forEach(r -> ids.add(number(r, "history_id")));
        for (var old : before) assertEquals(old, byId(after, "history_id", number(old, "history_id")), "旧历史不能改写");
        return after.stream().filter(r -> !ids.contains(number(r, "history_id"))).toList();
    }
    private void assertInvalidation(Map<String, List<Map<String, Object>>> before,
                                    Map<String, List<Map<String, Object>>> after,
                                    EventCancellationService.Detail cancelled) {
        assertEquals(before.get("registration_request"), after.get("registration_request"));
        assertEquals(before.get("registration_queue"), after.get("registration_queue"));
        assertEquals(before.get("event_review_history"), after.get("event_review_history"));
        var added = added(before.get("registration_history"), after.get("registration_history"));
        assertEquals(3, added.size());
        assertEquals(before.get("registration_current").size(), after.get("registration_current").size());
        for (var old : before.get("registration_current")) {
            long id = number(old, "registration_id");
            var current = byId(after.get("registration_current"), "registration_id", id);
            if (Set.of("CANCELLED", "EVENT_INVALIDATED").contains(old.get("state"))) {
                assertEquals(old, current, "学生取消和已失效原样保留"); continue;
            }
            var expected = new LinkedHashMap<>(old);
            expected.put("state", "EVENT_INVALIDATED"); expected.put("version_no", number(old, "version_no") + 1);
            assertEquals(expected, current, "除状态、版本外整行必须原样保留");
            var h = byId(added, "registration_id", id);
            assertEquals("EVENT_CANCEL", h.get("action")); assertEquals(old.get("state"), h.get("from_state"));
            assertEquals("EVENT_INVALIDATED", h.get("to_state"));
            assertEquals(number(old, "round_no"), number(h, "round_no"));
            assertEquals(number(current, "version_no"), number(h, "version_after"));
            assertEquals(old.get("wait_seq"), h.get("wait_seq"));
            assertEquals(adminId, number(h, "operator_user_id")); assertEquals(REASON, h.get("reason"));
            assertEquals(LocalDateTime.ofInstant(cancelled.cancellation().cancelledAt(), ZoneOffset.UTC), h.get("occurred_at"));
            assertNull(h.get("executor_type")); assertNull(h.get("trigger_source"));
        }
        assertEquals(1, after.get("event_cancellation_history").size());
        var audit = after.get("event_cancellation_history").get(0);
        assertEquals(adminId, number(audit, "actor_user_id")); assertEquals(REASON, audit.get("public_reason"));
        assertEquals("CANCEL", audit.get("action")); assertEquals(NOW, cancelled.cancellation().cancelledAt());
        assertEquals(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), audit.get("cancelled_at"));
        assertEquals(77L, number(after.get("registration_queue").get(0), "last_seq"));
        var expectedEvent = new LinkedHashMap<>(before.get("club_event").get(0));
        expectedEvent.put("lifecycle", "CANCELLED"); expectedEvent.put("public_cancellation_reason", REASON);
        assertEquals(expectedEvent, after.get("club_event").get(0), "活动仅生命周期和公开原因变化");
    }
    private void writeEvidence(String name, Map<String, Object> data) throws Exception {
        Path dir = Path.of(Objects.requireNonNull(System.getenv("STORY28_RACE_EVIDENCE_DIR"))).toAbsolutePath().normalize();
        assertTrue(Files.isDirectory(dir), "执行器必须预先创建独立证据目录");
        // 去除嵌套资源快照token；原始整表比较在脱敏前执行。
        JsonNode safe = JSON.valueToTree(data);
        redact(safe);
        Files.writeString(dir.resolve(name + ".json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(safe), StandardCharsets.UTF_8);
    }
    private static void redact(JsonNode node) {
        if (node.isObject()) {
            var object = (com.fasterxml.jackson.databind.node.ObjectNode) node;
            if (object.has("snapshot")) object.put("snapshot", "[REDACTED_NESTED_SNAPSHOT]");
            node.elements().forEachRemaining(EventCancellationCapacityRaceMySqlTest::redact);
        } else if (node.isArray()) node.elements().forEachRemaining(EventCancellationCapacityRaceMySqlTest::redact);
    }
    @Test void capacityCommitsThenCancellation_R03() throws Exception { race(false); }
    @Test void cancellationCommitsThenCapacityRejected_R04() throws Exception { race(true); }

    private void race(boolean cancelFirst) throws Exception {
        long id = mixed(); String name = cancelFirst ? "R04" : "R03";
        var before = snapshot();
        String capacityToken = manager(() -> capacity.read(id).event().editToken());
        String cancelToken = fixture.detail(id).cancellationToken();
        var afterFirst = new AtomicReference<Map<String, List<Map<String, Object>>>>();
        var firstResult = new AtomicReference<Object>(); var lock = new AtomicReference<Map<String, Object>>();
        var future = new AtomicReference<Future<?>>();
        var pool = Executors.newSingleThreadExecutor();
        Object lastResult = null; String rejectedCode = null;
        try {
            tx.execute(status -> {
                long owner = connectionId(); // 首个写服务自己取得活动锁，不用夹具预锁兜底。
                if (cancelFirst) firstResult.set(fixture.cancel(id, REASON, cancelToken));
                else firstResult.set(manager(() -> capacity.adjust(id, JSON.createObjectNode().put("capacity", 4), capacityToken)));
                afterFirst.set(snapshot());
                // 容量提交后的有效快照由持锁事务提供；等待线程直接进入取消写服务。
                // 这是服务层白盒用例，不冒充外部HTTP客户端提前取得未提交结果。
                String waitingCancellationToken = cancelFirst ? null : fixture.detail(id).cancellationToken();
                var connection = new CompletableFuture<Long>();
                Future<?> waiting = submitWaiting(pool, connection, () -> cancelFirst
                    ? manager(() -> capacity.adjust(id, JSON.createObjectNode().put("capacity", 4), capacityToken))
                    : fixture.cancel(id, REASON, waitingCancellationToken));
                future.set(waiting); confirmLockWait(name, owner, connection, waiting, "club_event", id);
                try {
                    var rows = lockWaitRows(owner, connection.get(10, TimeUnit.SECONDS), "club_event", id);
                    assertEquals(1, rows.size()); assertFalse(waiting.isDone()); lock.set(new LinkedHashMap<>(rows.get(0)));
                } catch (Exception e) { throw new AssertionError(e); }
                return null;
            });
            if (cancelFirst) {
                var failure = assertThrows(ExecutionException.class, () -> future.get().get(10, TimeUnit.SECONDS));
                var cause = assertInstanceOf(EventCapacityService.Failure.class, failure.getCause());
                assertEquals("EVENT_CAPACITY_CONFLICT", cause.code());
                assertEquals("当前状态或截止时间不允许调整容量，请核实最新活动。", cause.getMessage());
                rejectedCode = cause.code();
            } else lastResult = future.get().get(10, TimeUnit.SECONDS);
        } finally { stop(pool); }
        var after = snapshot();
        EventCancellationService.Detail cancelled = (EventCancellationService.Detail) (cancelFirst ? firstResult.get() : lastResult);
        if (cancelFirst) {
            assertInvalidation(before, afterFirst.get(), cancelled);
            assertEquals(afterFirst.get(), after, "R04容量拒绝后，七张业务表逐字段零写入");
            assertEquals(2, ((Number) after.get("club_event").get(0).get("capacity")).intValue());
        } else {
            var capacityResult = assertInstanceOf(EventCapacityService.Snapshot.class, firstResult.get());
            assertEquals(4, capacityResult.event().capacity()); assertEquals(3, capacityResult.occupied());
            var expandedEvent = new LinkedHashMap<>(before.get("club_event").get(0));
            expandedEvent.put("capacity", 4);
            assertEquals(expandedEvent, afterFirst.get().get("club_event").get(0));
            assertEquals(before.get("event_review_history"), afterFirst.get().get("event_review_history"));
            assertEquals(before.get("event_cancellation_history"), afterFirst.get().get("event_cancellation_history"));
            assertEquals(before.get("registration_request"), afterFirst.get().get("registration_request"));
            assertEquals(before.get("registration_queue"), afterFirst.get().get("registration_queue"));
            var promotions = added(before.get("registration_history"), afterFirst.get().get("registration_history"));
            assertEquals(1, promotions.size()); var promoted = promotions.get(0);
            assertEquals("PROMOTE", promoted.get("action")); assertEquals("WAITLISTED", promoted.get("from_state"));
            assertEquals("PROMOTED", promoted.get("to_state")); assertEquals("SYSTEM", promoted.get("executor_type"));
            assertEquals("CAPACITY_INCREASE", promoted.get("trigger_source")); assertEquals(managerId, number(promoted, "operator_user_id"));
            assertEquals(3L, number(promoted, "round_no")); assertEquals(8L, number(promoted, "version_after"));
            assertEquals(9L, number(promoted, "wait_seq"));
            assertEquals(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), promoted.get("occurred_at"));
            for (var old : before.get("registration_current")) {
                var expected = new LinkedHashMap<>(old);
                if ("WAITLISTED".equals(old.get("state"))) { expected.put("state", "PROMOTED"); expected.put("version_no", 8L); }
                assertEquals(expected, byId(afterFirst.get().get("registration_current"), "registration_id", number(old, "registration_id")));
            }
            assertInvalidation(afterFirst.get(), after, cancelled);
            var cancellation = byId(added(afterFirst.get().get("registration_history"), after.get("registration_history")),
                "registration_id", number(promoted, "registration_id"));
            assertEquals(9L, number(cancellation, "version_after")); assertEquals("PROMOTED", cancellation.get("from_state"));
            assertTrue(number(promoted, "history_id") < number(cancellation, "history_id"));
            assertEquals(4, ((Number) after.get("club_event").get(0).get("capacity")).intValue());
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("case", name); evidence.put("baseline", System.getenv("STORY28_RACE_SOURCE_REVISION"));
        evidence.put("execution", "PASS"); evidence.put("review", "PENDING_C");
        evidence.put("scope", "真实服务和独立事务；测试SecurityContext，不是并发HTTP/Session验收");
        evidence.put("eventId", id); evidence.put("adminUserId", adminId); evidence.put("managerUserId", managerId);
        evidence.put("lockWaitBeforeOwnerCommit", lock.get()); evidence.put("waitingFutureIncompleteWhenObserved", true);
        evidence.put("mismatchedConnectionsAndKeyRejected", true); evidence.put("rejectedCapacityCode", rejectedCode);
        evidence.put("before", before); evidence.put("afterFirstAction", afterFirst.get()); evidence.put("afterBothTransactions", after);
        evidence.put("assertions", List.of("逐条状态/版本/轮次/序号/注册时间", "完整旧历史和新历史字段",
            "全部请求字段及二进制标识HEX", "非零队列", "旧取消及已失效不变",
            cancelFirst ? "R04容量拒绝七表逐字段零写入" : "R03转正v7到v8再失效v9及历史顺序"));
        writeEvidence(name, evidence);
    }
}
