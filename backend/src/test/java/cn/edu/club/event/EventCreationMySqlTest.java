package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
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
class EventCreationMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc; static ClubService clubs; static EventCreationService events;
    static TransactionTemplate tx; static long userId, clubId; static ProbeClock clock;
    static final String HASH=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString());
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123999999Z");
    static class ProbeClock extends Clock {
        volatile Runnable probe=()->{};
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){probe.run();return NOW;}
    }
    @Configuration @EnableTransactionManagement static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean ClubRepository clubRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean EventCreationRepository eventRepository(JdbcTemplate jdbc){return new EventCreationRepository(jdbc);}
        @Bean CurrentUserProvider current(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider current){return new AccessAuthorizer(current);}
        @Bean ProbeClock clock(){return new ProbeClock();}
        @Bean BusinessTime time(ProbeClock clock){return new BusinessTime(clock);}
        @Bean EventCreationService events(EventCreationRepository repo,ClubService clubs,AccessAuthorizer access,BusinessTime time){return new EventCreationService(repo,clubs,access,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许本机隔离测试库");
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        var ds=context.getBean(DriverManagerDataSource.class);
        // This suite has its own fresh database; migrate 1-5 then add an intentionally minimal legacy row.
        Flyway.configure().dataSource(ds).target("5").load().migrate();
        jdbc.update("INSERT INTO club(name) VALUES ('legacy-migration')");
        long legacyClub=jdbc.queryForObject("SELECT club_id FROM club WHERE name='legacy-migration'",Long.class);
        jdbc.update("INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES (?,'PENDING_REVIEW','2030-01-02',1)",legacyClub);
        Flyway.configure().dataSource(ds).load().migrate();
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM club_event WHERE title IS NULL AND content IS NULL AND location IS NULL AND starts_at IS NULL AND created_at IS NULL AND lifecycle='PENDING_REVIEW'",Integer.class));
        jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");
        clubs=context.getBean(ClubService.class);events=context.getBean(EventCreationService.class);clock=context.getBean(ProbeClock.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        clock.probe=()->{};jdbc.update("DELETE FROM club_organizer");jdbc.update("DELETE FROM club_event");jdbc.update("DELETE FROM club");jdbc.update("DELETE FROM app_user");
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('manager',?,'CLUB_MANAGER')",HASH);
        userId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='manager'",Long.class);
        clubId=clubs.create("Club","").clubId();clubs.assign(userId,clubId);
    }
    static <T>T asManager(Supplier<T> action){
        var principal=new AuthenticatedUser(userId,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
    }
    ObjectNode valid(){try{return (ObjectNode)new ObjectMapper().readTree(EventCreationMvcTest.BODY);}catch(Exception e){throw new AssertionError(e);}}
    @Test void persistenceRefreshAndLegacyMigration(){
        var input=valid().put("deadline","2030-01-02T08:12:13.456987654+08:00").put("startsAt","2030-01-03T01:23:45.789123456-05:00");
        var created=asManager(()->events.create(input));var read=asManager(()->events.read(created.eventId()));
        assertEquals(Instant.parse("2030-01-02T00:12:13.456Z"),created.deadline());
        assertEquals(Instant.parse("2030-01-03T06:23:45.789Z"),created.startsAt());
        assertEquals(LocalDateTime.parse("2030-01-02T00:12:13.456"),jdbc.queryForObject("SELECT deadline FROM club_event WHERE event_id=?",LocalDateTime.class,created.eventId()));
        assertEquals(LocalDateTime.parse("2030-01-03T06:23:45.789"),jdbc.queryForObject("SELECT starts_at FROM club_event WHERE event_id=?",LocalDateTime.class,created.eventId()));
        assertEquals(created,read);assertEquals("X",read.title());assertEquals("L",read.location());
        assertEquals("PENDING_REVIEW",read.lifecycle());assertFalse(read.registrationClosed());assertNull(read.publicCancellationReason());
        assertEquals(Instant.parse("2030-01-01T00:00:00.123Z"),read.createdAt());assertEquals(1,asManager(()->events.list()).size());
    }
    @Test void unicodeMaximaRoundtripThroughMysql() {
        var input=valid().put("title","😀".repeat(100)).put("location","😀".repeat(200)).put("content","😀".repeat(5000));
        var created=asManager(()->events.create(input));var read=asManager(()->events.read(created.eventId()));
        assertEquals(input.get("title").textValue(),read.title());assertEquals(input.get("location").textValue(),read.location());assertEquals(input.get("content").textValue(),read.content());
        assertEquals(input.get("title").textValue(),jdbc.queryForObject("SELECT title FROM club_event WHERE event_id=?",String.class,created.eventId()));
        assertEquals(input.get("location").textValue(),jdbc.queryForObject("SELECT location FROM club_event WHERE event_id=?",String.class,created.eventId()));
        assertEquals(input.get("content").textValue(),jdbc.queryForObject("SELECT content FROM club_event WHERE event_id=?",String.class,created.eventId()));
    }
    @Test void invalidTimeAndInputNeverPersistIncludingMillisBoundaries(){
        for(String deadline:new String[]{"2030-01-01T00:00:00.123999999Z","2030-01-01T00:00:00.122Z","2030-01-03T00:00:00Z","2030-01-04T00:00:00Z"}){
            var body=valid().put("deadline",deadline);assertThrows(EventInputFailure.class,()->asManager(()->events.create(body)));
        }
        var equalAfterTruncation=valid().put("deadline","2030-01-02T00:00:00.123000001Z").put("startsAt","2030-01-02T00:00:00.123999999Z");
        assertThrows(EventInputFailure.class,()->asManager(()->events.create(equalAfterTruncation)));
        assertThrows(EventInputFailure.class,()->asManager(()->events.create(valid().put("clubId",clubId))));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
        assertNotNull(asManager(()->events.create(valid().put("deadline","2030-01-01T00:00:00.124Z"))));
    }
    @Test void outerFailureRollsBackCreatedEvent(){
        assertThrows(IllegalStateException.class,()->asManager(()->tx.execute(status->{events.create(valid());throw new IllegalStateException("rollback");})));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
    }
    @Test void currentMembershipControlsHistoricalAccessAndDisabledReads(){
        var old=asManager(()->events.create(valid()));long other=clubs.create("Other","").clubId();clubs.assign(userId,other);
        assertThrows(ResourceNotFoundException.class,()->asManager(()->events.read(old.eventId())));assertTrue(asManager(()->events.list()).isEmpty());
        var fresh=asManager(()->events.create(valid()));assertEquals(other,fresh.clubId());assertEquals(clubId,jdbc.queryForObject("SELECT club_id FROM club_event WHERE event_id=?",Long.class,old.eventId()));
        clubs.disable(other);assertEquals(fresh,asManager(()->events.read(fresh.eventId())));
        assertEquals("CLUB_DISABLED",assertThrows(ClubFailure.class,()->asManager(()->events.create(valid()))).code());
        clubs.assign(userId,null);assertEquals("RESOURCE_NOT_FOUND",assertThrows(ClubFailure.class,()->asManager(()->events.create(valid()))).code());
    }
    @Test void clockIsReadOnlyAfterUserMembershipAndClubAreLocked() throws Exception {
        var pool=Executors.newSingleThreadExecutor();
        try{
            clock.probe=()->{
                for(String sql:new String[]{"SELECT user_id FROM app_user WHERE user_id="+userId+" FOR UPDATE NOWAIT","SELECT user_id FROM club_organizer WHERE user_id="+userId+" FOR UPDATE NOWAIT","SELECT club_id FROM club WHERE club_id="+clubId+" FOR UPDATE NOWAIT"}){
                    try{var f=pool.submit(()->tx.execute(t->jdbc.queryForObject(sql,Long.class)));var ex=assertThrows(ExecutionException.class,()->f.get(5,TimeUnit.SECONDS));assertInstanceOf(org.springframework.dao.DataAccessException.class,ex.getCause());assertEquals(3572,((java.sql.SQLException)((org.springframework.dao.DataAccessException)ex.getCause()).getRootCause()).getErrorCode());}catch(Exception e){throw new AssertionError(e);}
                }
            };
            asManager(()->events.create(valid()));
        }finally{clock.probe=()->{};pool.shutdownNow();}
    }
    @Test void disableBeforeSubmissionCommitsMakesWaitingCreateReject() throws Exception {
        var pool=Executors.newSingleThreadExecutor();var started=new CountDownLatch(1);
        try{
            Future<?>[] work=new Future<?>[1];
            tx.executeWithoutResult(t->{
                clubs.disable(clubId);
                work[0]=pool.submit(()->{started.countDown();return asManager(()->events.create(valid()));});
                try{assertTrue(started.await(5,TimeUnit.SECONDS));awaitLockWait();assertFalse(work[0].isDone());}catch(InterruptedException e){throw new AssertionError(e);}
            });
            var ex=assertThrows(ExecutionException.class,()->work[0].get(5,TimeUnit.SECONDS));assertEquals("CLUB_DISABLED",((ClubFailure)ex.getCause()).code());
            assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM club_event",Integer.class));
        }finally{pool.shutdownNow();}
    }
    @Test void reassignmentBeforeSubmissionCommitsUsesNewClub() throws Exception {
        long other=clubs.create("Other","").clubId();var pool=Executors.newSingleThreadExecutor();var started=new CountDownLatch(1);
        try{
            java.util.concurrent.atomic.AtomicReference<Future<EventCreationRepository.Event>> pending=new java.util.concurrent.atomic.AtomicReference<>();
            tx.executeWithoutResult(t->{
                clubs.assign(userId,other);
                pending.set(pool.submit(()->{started.countDown();return asManager(()->events.create(valid()));}));
                try{assertTrue(started.await(5,TimeUnit.SECONDS));awaitLockWait();assertFalse(pending.get().isDone());}catch(InterruptedException e){throw new AssertionError(e);}
            });
            assertEquals(other,pending.get().get(5,TimeUnit.SECONDS).clubId());
        }finally{pool.shutdownNow();}
    }
    @Test void creationBeforeDisableCommitsKeepsPendingHistory() throws Exception {
        var pool=Executors.newSingleThreadExecutor();var started=new CountDownLatch(1);
        try{
            Future<?>[] pending=new Future<?>[1];
            var created=asManager(()->tx.execute(t->{
                var event=events.create(valid());pending[0]=pool.submit(()->{started.countDown();clubs.disable(clubId);return null;});
                try{assertTrue(started.await(5,TimeUnit.SECONDS));awaitLockWait();assertFalse(pending[0].isDone());}catch(InterruptedException e){throw new AssertionError(e);}return event;
            }));
            pending[0].get(5,TimeUnit.SECONDS);assertEquals(created,asManager(()->events.read(created.eventId())));
            assertEquals("CLUB_DISABLED",assertThrows(ClubFailure.class,()->asManager(()->events.create(valid()))).code());
        }finally{pool.shutdownNow();}
    }
    static void awaitLockWait() throws InterruptedException {
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<limit){
            int waits=jdbc.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID AND l.ENGINE=w.ENGINE WHERE l.OBJECT_SCHEMA=DATABASE() AND l.OBJECT_NAME IN ('app_user','club')",Integer.class);
            if(waits>0)return;
            Thread.sleep(20);
        }
        fail("No actual InnoDB lock wait observed for isolated event creation transaction");
    }

}
