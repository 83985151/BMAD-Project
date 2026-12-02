package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="EVENT_CREATION_MYSQL_TEST",matches="true")
class EventReviewMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc, observer; static String schema; static ClubService clubs; static EventCreationService events;
    static EventReviewService reviewer; static RejectedEventResubmitService resubmitter; static long adminId, secondAdminId;
    static PendingEventEditService editor; static TransactionTemplate tx; static long userId, clubId; static ProbeClock clock;
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString());
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123999999Z");
    static class ProbeClock extends Clock {
        volatile Runnable probe=()->{}; volatile Instant value=NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){probe.run();return value;}
    }
    /** A test-only pause after the production SELECT FOR UPDATE has actually acquired its row. */
    static class ProbeEventRepository extends EventCreationRepository {
        volatile Runnable afterLock=()->{};
        ProbeEventRepository(JdbcTemplate jdbc){super(jdbc);}
        @Override public java.util.Optional<Event> lock(long id){
            var event=super.lock(id);afterLock.run();return event;
        }
    }
    @Configuration @EnableTransactionManagement static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean ClubRepository clubRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean EventCreationRepository eventRepository(JdbcTemplate jdbc){return new ProbeEventRepository(jdbc);}
        @Bean CurrentUserProvider current(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider current){return new AccessAuthorizer(current);}
        @Bean ProbeClock clock(){return new ProbeClock();}
        @Bean BusinessTime time(ProbeClock clock){return new BusinessTime(clock);}
        @Bean PendingEventEditService editor(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new PendingEventEditService(repo,clubs,access,time);}
        @Bean ObjectMapper mapper(){return new ObjectMapper().findAndRegisterModules();}
        @Bean EventReviewRepository reviews(JdbcTemplate jdbc){return new EventReviewRepository(jdbc);}
        @Bean EventReviewService reviewer(EventCreationRepository repo,EventReviewRepository reviews,ClubService clubs,AccessAuthorizer access,BusinessTime time,ObjectMapper mapper){return new EventReviewService(repo,reviews,clubs,access,time,mapper);}
        @Bean RejectedEventResubmitService resubmitter(EventCreationRepository repo,EventReviewRepository reviews,EventReviewService reviewer,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new RejectedEventResubmitService(repo,reviews,reviewer,clubs,access,time);}
        @Bean EventCreationService events(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new EventCreationService(repo,clubs,access,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许本机隔离测试库");
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        var ds=context.getBean(DriverManagerDataSource.class);
        schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        String observerUser=System.getenv("CLUB_MANAGEMENT_OBSERVER_USER");
        String observerPassword=System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD");
        if(observerUser==null || observerPassword==null)throw new IllegalArgumentException("需要独立只读锁观测账号");
        observer=new JdbcTemplate(new DriverManagerDataSource(
            ds.getUrl().replace("/"+schema+"?","/performance_schema?")+"&connectTimeout=2000&socketTimeout=2000",
            observerUser,observerPassword));
        observer.setQueryTimeout(2);
        assertEquals("performance_schema",observer.queryForObject("SELECT DATABASE()",String.class));
        // This suite has its own fresh database; migrate 1-5 then add an intentionally minimal legacy row.
        Flyway.configure().dataSource(ds).target("5").load().migrate();
        jdbc.update("INSERT INTO club(name) VALUES ('legacy-migration')");
        long legacyClub=jdbc.queryForObject("SELECT club_id FROM club WHERE name='legacy-migration'",Long.class);
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES (?,'PENDING_REVIEW','2030-01-02',1)",legacyClub);
        Flyway.configure().dataSource(ds).load().migrate();
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_event WHERE title IS NULL AND content IS NULL AND location IS NULL AND starts_at IS NULL AND created_at IS NULL AND lifecycle='PENDING_REVIEW'",Integer.class));
        jdbc.update("DELETE FROM event_review_history");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");
        clubs=context.getBean(ClubService.class);events=context.getBean(EventCreationService.class);clock=context.getBean(ProbeClock.class);
        editor=context.getBean(PendingEventEditService.class);reviewer=context.getBean(EventReviewService.class);resubmitter=context.getBean(RejectedEventResubmitService.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        ((ProbeEventRepository)context.getBean(EventCreationRepository.class)).afterLock=()->{};
        clock.probe=()->{};clock.value=NOW;jdbc.update("DELETE FROM club_organizer");jdbc.update("DELETE FROM event_review_history");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");jdbc.update("DELETE FROM app_user");
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('manager',?,'CLUB_MANAGER')",HASH);
        userId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='manager'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('admin',?,'ADMIN')",HASH);
        adminId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='admin'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('admin2',?,'ADMIN')",HASH);
        secondAdminId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='admin2'",Long.class);
        clubId=clubs.create("Club","").clubId();clubs.assign(userId,clubId);
    }
    static <T>T asManager(Supplier<T> action){
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=new AuthenticatedUser(userId,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    ObjectNode valid(){try{return (ObjectNode)new ObjectMapper().readTree(EventCreationMvcTest.BODY);}catch(Exception e){throw new AssertionError(e);}}
    static <T>T asAdmin(Supplier<T> action){
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=new AuthenticatedUser(Thread.currentThread().getName().startsWith("pool-")?secondAdminId:adminId,"admin","",UserRole.ADMIN,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    com.fasterxml.jackson.databind.JsonNode opinion(String value){return new ObjectMapper().createObjectNode().put("opinion",value);}
    EventReviewService.Detail detail(long id){return asAdmin(()->reviewer.read(id));}
    long count(long id){return jdbc.queryForObject("SELECT COUNT(*) FROM event_review_history WHERE event_id=?",Long.class,id);}
    @Test void approvePersistsTrustedAuditAndUtcSnapshot(){
        var event=asManager(()->events.create(valid()));var before=detail(event.eventId());
        var done=asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),before.reviewToken()));
        assertEquals("PUBLISHED",done.event().lifecycle());assertEquals(1,count(event.eventId()));
        var audit=done.history().get(0);assertEquals(Long.toString(adminId),audit.actorUserId());assertEquals("APPROVE",audit.action());
        assertEquals(BusinessTime.normalize(NOW),audit.reviewedAt());assertTrue(audit.snapshot().contains("PENDING_REVIEW"));
        assertEquals("",asManager(()->reviewer.managerResult(event.eventId())).latestOutcome().opinion());
        assertThrows(PendingEventConflict.class,()->asAdmin(()->reviewer.review(event.eventId(),false,opinion("late"),before.reviewToken())));
    }
    @Test void rejectResubmitSameContentKeepsHistoryAndInvalidatesOldReviewSnapshot(){
        var event=asManager(()->events.create(valid()));var old=detail(event.eventId());
        asAdmin(()->reviewer.review(event.eventId(),false,opinion("  修改说明  "),old.reviewToken()));
        var result=asManager(()->reviewer.managerResult(event.eventId()));assertEquals("修改说明",result.latestOutcome().opinion());
        var again=asManager(()->resubmitter.resubmit(event.eventId(),valid(),result.reviewToken()));
        assertEquals(event.eventId(),again.eventId());assertEquals(event.createdAt(),again.createdAt());assertEquals("PENDING_REVIEW",again.lifecycle());
        assertThrows(PendingEventConflict.class,()->asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),old.reviewToken())));
        var done=asAdmin(()->reviewer.review(event.eventId(),true,opinion("ok"),detail(event.eventId()).reviewToken()));assertEquals(2,done.history().size());
    }
    @Test void disabledAndDeadlineStillAllowRejectionButNotApprovalOrResubmit(){
        var event=asManager(()->events.create(valid()));clubs.disable(clubId);var before=detail(event.eventId());
        assertThrows(ClubFailure.class,()->asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),before.reviewToken())));
        var rejected=asAdmin(()->reviewer.review(event.eventId(),false,opinion("disabled"),before.reviewToken()));
        assertThrows(ClubFailure.class,()->asManager(()->resubmitter.resubmit(event.eventId(),valid(),rejected.reviewToken())));
        assertEquals(1,count(event.eventId()));
    }
    @Test void auditInsertFailureRollsBackTransition(){
        var event=asManager(()->events.create(valid()));var before=detail(event.eventId());
        jdbc.execute("CREATE TRIGGER review_test_fail BEFORE INSERT ON event_review_history FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='test rollback'");
        try {assertThrows(org.springframework.dao.DataAccessException.class,()->asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),before.reviewToken())));}
        finally {jdbc.execute("DROP TRIGGER review_test_fail");}
        assertEquals("PENDING_REVIEW",detail(event.eventId()).event().lifecycle());assertEquals(0,count(event.eventId()));
    }
    @Test void managerOwnershipAndResubmitFieldTimeRestrictions(){
        var event=asManager(()->events.create(valid()));var rejected=asAdmin(()->reviewer.review(event.eventId(),false,opinion("fix"),detail(event.eventId()).reviewToken()));
        assertThrows(EventInputFailure.class,()->asManager(()->resubmitter.resubmit(event.eventId(),valid().put("actorUserId",adminId),rejected.reviewToken())));
        clock.value=event.deadline();assertThrows(EventInputFailure.class,()->asManager(()->resubmitter.resubmit(event.eventId(),valid(),rejected.reviewToken())));
        long other=clubs.create("Other","").clubId();clubs.assign(userId,other);
        assertThrows(ResourceNotFoundException.class,()->asManager(()->reviewer.managerResult(event.eventId())));
        assertThrows(ResourceNotFoundException.class,()->asManager(()->resubmitter.resubmit(event.eventId(),valid(),rejected.reviewToken())));
        assertEquals(1,count(event.eventId()));
    }
    @Test void queueStablePaginationAndNonPendingExcluded(){
        for(int i=0;i<102;i++)asManager(()->events.create(valid()));
        var first=asAdmin(()->reviewer.queue(0));assertEquals(100,first.size());assertEquals("Club",first.get(0).clubName());
        long last=Long.parseLong(first.get(99).eventId());var second=asAdmin(()->reviewer.queue(last));assertEquals(2,second.size());
        long id=Long.parseLong(first.get(0).eventId());asAdmin(()->reviewer.review(id,false,opinion("fix"),detail(id).reviewToken()));
        assertEquals(100,asAdmin(()->reviewer.queue(0)).size());
    }
    @Test void twoAdministratorsOnlyOneReviewCommits() throws Exception {
        var event=asManager(()->events.create(valid()));var before=detail(event.eventId());
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            asAdmin(()->tx.execute(status->{reviewer.review(event.eventId(),true,opinion("first"),before.reviewToken());
                long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->asAdmin(()->reviewer.review(event.eventId(),false,opinion("second"),before.reviewToken())));
                confirmLockWait("review-before-review",owner,connection,pending[0],"club_event",event.eventId());return null;}));
            assertInstanceOf(PendingEventConflict.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
            assertEquals(1,count(event.eventId()));assertEquals("PUBLISHED",detail(event.eventId()).event().lifecycle());
        }finally{stop(pool);}
    }
    @Test void editAndReviewSerializeBothDirections() throws Exception {
        for(boolean editFirst:List.of(true,false)){
            var event=asManager(()->events.create(valid()));var before=detail(event.eventId());
            var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.execute(status->{
                    if(editFirst)asManager(()->editor.edit(event.eventId(),valid().put("title","new"),PendingEventEditService.editToken(event)));
                    else asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),before.reviewToken()));
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->editFirst?
                        asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),before.reviewToken())):
                        asManager(()->editor.edit(event.eventId(),valid().put("title","new"),PendingEventEditService.editToken(event))));
                    confirmLockWait(editFirst?"edit-before-review":"review-before-edit",owner,connection,pending[0],"club_event",event.eventId());return null;});
                assertInstanceOf(PendingEventConflict.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
                assertEquals(editFirst?0:1,count(event.eventId()));
            }finally{stop(pool);}
        }
    }
    @Test void disableAndDeadlineRecheckedAfterClubLockWait() throws Exception {
        for(boolean disable:List.of(false,true)){
            var event=asManager(()->events.create(valid()));var before=detail(event.eventId());
            var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.execute(status->{jdbc.queryForObject("SELECT club_id FROM club WHERE club_id=? FOR UPDATE",Long.class,clubId);
                    if(disable)clubs.disable(clubId);
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->asAdmin(()->reviewer.review(event.eventId(),true,opinion(""),before.reviewToken())));
                    confirmLockWait(disable?"disable-before-review":"deadline-before-review",owner,connection,pending[0],"club",clubId);
                    if(!disable)clock.value=event.deadline();return null;});
                var cause=assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause();
                if(disable)assertInstanceOf(ClubFailure.class,cause);else assertInstanceOf(PendingEventConflict.class,cause);
                assertEquals(0,count(event.eventId()));assertEquals("PENDING_REVIEW",detail(event.eventId()).event().lifecycle());
                asAdmin(()->reviewer.review(event.eventId(),false,opinion("reject still allowed"),before.reviewToken()));clock.value=NOW;
            }finally{stop(pool);}
        }
    }
    @Test void resubmitAndOldReviewContendInBothLockOrdersWithoutDuplicateHistory() throws Exception {
        for(boolean resubmitFirst:List.of(true,false)){
            var event=asManager(()->events.create(valid()));var old=detail(event.eventId());
            var rejected=asAdmin(()->reviewer.review(event.eventId(),false,opinion("original rejection"),old.reviewToken()));
            var resubmitToken=asManager(()->reviewer.managerResult(event.eventId())).reviewToken();
            var originalHistory=rejected.history();
            var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            var probe=(ProbeEventRepository)context.getBean(EventCreationRepository.class);
            try {
                if(resubmitFirst){
                    var committed=asManager(()->tx.execute(status->{
                        var result=resubmitter.resubmit(event.eventId(),valid(),resubmitToken);
                        long owner=connectionId();
                        pending[0]=submitWaiting(pool,connection,()->asAdmin(()->reviewer.review(event.eventId(),true,opinion("stale approval"),old.reviewToken())));
                        confirmLockWait("resubmit-before-old-review",owner,connection,pending[0],"club_event",event.eventId());
                        return result;
                    }));
                    assertEquals(event,committed,"同内容重提保留原ID、创建时间及六字段");
                    assertInstanceOf(PendingEventConflict.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
                } else {
                    // Pause the real old-review call immediately after its repository acquires the event lock.
                    probe.afterLock=()->{
                        probe.afterLock=()->{};
                        long owner=connectionId();
                        pending[0]=submitWaiting(pool,connection,()->asManager(()->resubmitter.resubmit(event.eventId(),valid(),resubmitToken)));
                        confirmLockWait("old-review-before-resubmit",owner,connection,pending[0],"club_event",event.eventId());
                    };
                    assertThrows(PendingEventConflict.class,()->asAdmin(()->reviewer.review(event.eventId(),true,opinion("stale approval"),old.reviewToken())));
                    assertEquals(event,pending[0].get(10,TimeUnit.SECONDS),"旧审核冲突回滚释放锁后，重提成功");
                }
                var current=detail(event.eventId());
                assertEquals(ManagerEventController.EventView.from(event),current.event());
                assertEquals(originalHistory,current.history(),"冲突请求不能增加或覆盖原驳回历史");
                assertEquals(1,count(event.eventId()));
                assertNotEquals(old.reviewToken(),current.reviewToken(),"同内容重提不得恢复旧审核token");
                var approved=asAdmin(()->reviewer.review(event.eventId(),true,opinion("fresh approval"),current.reviewToken()));
                assertEquals("PUBLISHED",approved.event().lifecycle());
                assertEquals(2,count(event.eventId()),"仅新的合法审核追加一条历史");
                assertEquals(originalHistory.get(0),approved.history().get(0));
            } finally {probe.afterLock=()->{};stop(pool);}
        }
    }
    @Test void concurrentResubmitsWithSameTokenOnlyOneCommitsAndHistoryStaysUnique() throws Exception {
        var event=asManager(()->events.create(valid()));
        var rejected=asAdmin(()->reviewer.review(event.eventId(),false,opinion("fix"),detail(event.eventId()).reviewToken()));
        String token=asManager(()->reviewer.managerResult(event.eventId())).reviewToken();
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            var winner=asManager(()->tx.execute(status->{
                var result=resubmitter.resubmit(event.eventId(),valid().put("title","winner"),token);
                long owner=connectionId();
                pending[0]=submitWaiting(pool,connection,()->asManager(()->resubmitter.resubmit(event.eventId(),valid().put("title","loser"),token)));
                confirmLockWait("resubmit-before-resubmit",owner,connection,pending[0],"club_event",event.eventId());
                return result;
            }));
            assertInstanceOf(PendingEventConflict.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
            assertEquals(winner,context.getBean(EventCreationRepository.class).find(event.eventId(),clubId).orElseThrow(),"失败重提不能夹带覆盖任何字段");
            assertEquals("PENDING_REVIEW",winner.lifecycle());assertEquals("winner",winner.title());
            assertEquals(event.eventId(),winner.eventId());assertEquals(event.createdAt(),winner.createdAt());
            assertEquals(1,count(event.eventId()));assertEquals(rejected.history(),detail(event.eventId()).history());
            assertThrows(PendingEventConflict.class,()->asManager(()->resubmitter.resubmit(event.eventId(),valid(),token)));
            assertEquals(1,count(event.eventId()),"旧token重试仍无新增审核历史");
            var approved=asAdmin(()->reviewer.review(event.eventId(),true,opinion("approved after resubmit"),detail(event.eventId()).reviewToken()));
            assertEquals(2,approved.history().size());assertEquals(rejected.history().get(0),approved.history().get(0));
        } finally {stop(pool);}
    }
    @Test void pendingQueuePagesRemainStableAndReadDoesNotWaitForEventWriter() throws Exception {
        var ids=new java.util.ArrayList<Long>();
        for(int i=0;i<101;i++) ids.add(asManager(()->events.create(valid())).eventId());
        var first=asAdmin(()->reviewer.queue(0));
        assertEquals(100,first.size());
        assertEquals(ids.subList(0,100).stream().map(String::valueOf).toList(),first.stream().map(EventReviewService.QueueItem::eventId).toList());
        assertEquals(List.of(Long.toString(ids.get(100))),asAdmin(()->reviewer.queue(ids.get(99))).stream().map(EventReviewService.QueueItem::eventId).toList());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='club_event' AND index_name='ix_club_event_lifecycle_id'",Integer.class));
        var pool=Executors.newSingleThreadExecutor();
        try {
            tx.execute(status->{
                jdbc.queryForObject("SELECT event_id FROM club_event WHERE event_id=? FOR UPDATE",Long.class,ids.get(0));
                var read=pool.submit(()->asAdmin(()->reviewer.queue(0)));
                try { assertEquals(100,read.get(5,TimeUnit.SECONDS).size(),"普通队列读取不能等待未提交活动写锁"); }
                catch(Exception failure){throw new AssertionError("队列读取等待了活动写锁",failure);}
                return null;
            });
        } finally { stop(pool); }
    }
    static long connectionId() { return jdbc.queryForObject("SELECT CONNECTION_ID()",Long.class); }

    static <T> Future<T> submitWaiting(ExecutorService pool,CompletableFuture<Long> connection,Supplier<T> action) {
        return pool.submit(()->{
            try {
                return tx.execute(status->{
                    connection.complete(connectionId());
                    return action.get();
                });
            } catch(RuntimeException | Error failure) {
                connection.completeExceptionally(failure);
                throw failure;
            }
        });
    }

    static void confirmLockWait(String scenario,long owner,CompletableFuture<Long> connection,
                                Future<?> waiter,String table,long key) {
        try {
            long waiting=connection.get(10,TimeUnit.SECONDS);
            assertNotEquals(owner,waiting,"观测连接必须来自另一事务");
            long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
            while(System.nanoTime()<limit) {
                var rows=lockWaitRows(owner,waiting,table,key);
                if(!rows.isEmpty()) {
                    assertEquals(1,rows.size(),"必须精确匹配本次主键锁依赖");
                    assertFalse(waiter.isDone(),"放锁前等待事务必须仍未结束");
                    // 反向连接和其他主键不能被同一观测查询误认为本次等待。
                    assertTrue(lockWaitRows(waiting,owner,table,key).isEmpty());
                    assertTrue(lockWaitRows(owner,waiting,table,key+1).isEmpty());
                    var evidence=rows.get(0);
                    evidence.put("scenario",scenario);
                    evidence.put("expected_key",key);
                    evidence.put("confirmed_before_owner_commit",true);
                    evidence.put("waiter_incomplete_when_observed",true);
                    evidence.put("mismatched_connection_and_key_rejected",true);
                    System.out.println("EVENT_REVIEW_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
                    return;
                }
                if(waiter.isDone()) {
                    waiter.get();
                    fail("等待者已结束但没有观测到本次主键锁等待");
                }
                // 只为观测轮询让出时间，不以固定睡眠证明锁已发生。
                Thread.sleep(20);
            }
            fail("未观测到指定等待连接被指定持锁连接阻塞在指定主键；本用例失败");
        } catch(InterruptedException failure) {
            Thread.currentThread().interrupt();throw new AssertionError("锁等待观测被中断",failure);
        } catch(Exception failure) { throw new AssertionError("锁等待观测失败",failure); }
    }

    static List<Map<String,Object>> lockWaitRows(long owner,long waiting,String table,long key) {
        return observer.queryForList("""
            SELECT requester.PROCESSLIST_ID AS waiting_connection,
                   blocker.PROCESSLIST_ID AS blocking_connection,
                   requested.OBJECT_SCHEMA AS object_schema,
                   requested.OBJECT_NAME AS object_name,
                   requested.INDEX_NAME AS index_name,
                   requested.LOCK_TYPE AS lock_type,
                   requested.LOCK_DATA AS record_key,
                   held.LOCK_DATA AS blocking_record_key,
                   requested.LOCK_MODE AS waiting_mode,
                   held.LOCK_MODE AS blocking_mode,
                   requested.LOCK_STATUS AS waiting_status,
                   held.LOCK_STATUS AS blocking_status
            FROM performance_schema.data_lock_waits waits
            JOIN performance_schema.threads requester ON requester.THREAD_ID=waits.REQUESTING_THREAD_ID
            JOIN performance_schema.threads blocker ON blocker.THREAD_ID=waits.BLOCKING_THREAD_ID
            JOIN performance_schema.data_locks requested
              ON requested.ENGINE=waits.ENGINE AND requested.ENGINE_LOCK_ID=waits.REQUESTING_ENGINE_LOCK_ID
            JOIN performance_schema.data_locks held
              ON held.ENGINE=waits.ENGINE AND held.ENGINE_LOCK_ID=waits.BLOCKING_ENGINE_LOCK_ID
            WHERE requester.PROCESSLIST_ID=? AND blocker.PROCESSLIST_ID=?
              AND requested.OBJECT_SCHEMA=? AND held.OBJECT_SCHEMA=?
              AND requested.OBJECT_NAME=? AND held.OBJECT_NAME=?
              AND requested.INDEX_NAME='PRIMARY' AND held.INDEX_NAME='PRIMARY'
              AND requested.LOCK_TYPE='RECORD' AND held.LOCK_TYPE='RECORD'
              AND requested.LOCK_DATA=? AND held.LOCK_DATA=?
              AND requested.LOCK_STATUS='WAITING' AND held.LOCK_STATUS='GRANTED'
            """,waiting,owner,schema,schema,table,table,Long.toString(key),Long.toString(key));
    }

    static void stop(ExecutorService pool) throws InterruptedException {
        pool.shutdownNow();
        assertTrue(pool.awaitTermination(10,TimeUnit.SECONDS),"等待线程应已结束，不遗留后台事务");
    }
}
