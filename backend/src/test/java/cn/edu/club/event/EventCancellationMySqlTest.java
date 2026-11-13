package cn.edu.club.event;

import cn.edu.club.security.*;
import cn.edu.club.club.*;
import cn.edu.club.time.BusinessTime;
import com.fasterxml.jackson.databind.*;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="EVENT_CANCELLATION_MYSQL_TEST",matches="true")
class EventCancellationMySqlTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc,observer; static String schema;
    static EventCancellationService service; static EventCreationRepository events; static ProbeCancellationRepository audits;
    static FixtureAdapter adapter; static TransactionTemplate tx; static long adminId,clubId;
    static MockMvc queryMvc; static long studentId;
    static EventCapacityService capacity; static FixtureCapacityAdapter capacityAdapter; static long managerId;
    static final Instant NOW=Instant.parse("2030-01-01T00:00:00.123Z");
    static class ProbeCancellationRepository extends EventCancellationRepository {
        boolean failResult;
        ProbeCancellationRepository(JdbcTemplate jdbc,EventCreationRepository events){super(jdbc,events);}
        @Override public Optional<Cancellation> latest(long id){var result=super.latest(id);if(failResult && result.isPresent())throw new IllegalStateException("result read failure");return result;}
    }
    /** Test fixture only: never installed in production or used as C integration evidence. */
    static class FixtureAdapter implements EventCancellationRegistrationPort {
        final JdbcTemplate jdbc; final EventCreationRepository events;
        boolean failAfterWrite; long connection;
        public void setFailure(boolean value){failAfterWrite=value;}
        public void reset(){failAfterWrite=false;connection=0;}
        public long connection(){return connection;}
        FixtureAdapter(JdbcTemplate jdbc,EventCreationRepository events){this.jdbc=jdbc;this.events=events;}
        @Override @Transactional(propagation=Propagation.MANDATORY,rollbackFor=Exception.class)
        public void invalidate(long id,long actor,Instant now,String reason){
            connection=events.requireWriteTransaction();
            assertEquals("CANCELLED",jdbc.queryForObject("SELECT lifecycle FROM club_event WHERE event_id=?",String.class,id));
            jdbc.update("INSERT INTO cancellation_fixture_history(registration_id,event_id,previous_status,reason) SELECT registration_id,event_id,status,? FROM cancellation_fixture WHERE event_id=? AND status IN ('EFFECTIVE','PROMOTED','WAITLISTED')",reason,id);
            jdbc.update("UPDATE cancellation_fixture SET status='EVENT_CANCELLED',reason=? WHERE event_id=? AND status IN ('EFFECTIVE','PROMOTED','WAITLISTED')",reason,id);
            if(failAfterWrite)throw new IllegalStateException("fixture invalidation failure");
        }
    }
    /** Independent SQL fixture only; this adapter never touches C's production registration tables. */
    static class FixtureCapacityAdapter implements RegistrationCapacitySupport {
        final JdbcTemplate jdbc; final EventCreationRepository events;
        int promotionCalls;
        FixtureCapacityAdapter(JdbcTemplate jdbc,EventCreationRepository events){this.jdbc=jdbc;this.events=events;}
        @Override public int occupied(long id){
            events.requireWriteTransaction();
            return jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND status IN ('EFFECTIVE','PROMOTED')",Integer.class,id);
        }
        @Override public int promoteWaitlisted(long id,Instant now){
            events.requireWriteTransaction();promotionCalls++;
            assertEquals(NOW,now);
            int room=jdbc.queryForObject("SELECT capacity FROM club_event WHERE event_id=?",Integer.class,id)-occupied(id);
            var ids=jdbc.queryForList("SELECT registration_id FROM cancellation_fixture WHERE event_id=? AND status='WAITLISTED' ORDER BY registration_id LIMIT ? FOR UPDATE",Long.class,id,room);
            for(long registration:ids){
                jdbc.update("INSERT INTO cancellation_fixture_history(registration_id,event_id,previous_status,reason) VALUES (?,?,'WAITLISTED','capacity promotion')",registration,id);
                jdbc.update("UPDATE cancellation_fixture SET status='PROMOTED' WHERE registration_id=?",registration);
            }
            return ids.size();
        }
    }
    @Configuration @EnableTransactionManagement(proxyTargetClass=true) static class Config {
        @Bean DriverManagerDataSource dataSource(){return new DriverManagerDataSource(System.getenv("CLUB_MANAGEMENT_TEST_URL"),System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));}
        @Bean JdbcTemplate jdbc(DriverManagerDataSource ds){return new JdbcTemplate(ds);}
        @Bean PlatformTransactionManager manager(DriverManagerDataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean EventCreationRepository events(JdbcTemplate jdbc){return new EventCreationRepository(jdbc);}
        @Bean ProbeCancellationRepository audits(JdbcTemplate jdbc,EventCreationRepository events){return new ProbeCancellationRepository(jdbc,events);}
        @Bean FixtureAdapter adapter(JdbcTemplate jdbc,EventCreationRepository events){return new FixtureAdapter(jdbc,events);}
        @Bean CurrentUserProvider current(){return new CurrentUserProvider();}
        @Bean AccessAuthorizer access(CurrentUserProvider current){return new AccessAuthorizer(current);}
        @Bean ClubRepository clubRepository(JdbcTemplate jdbc){return new ClubRepository(jdbc);}
        @Bean ClubService clubs(ClubRepository repository){return new ClubService(repository);}
        @Bean FixtureCapacityAdapter capacityAdapter(JdbcTemplate jdbc,EventCreationRepository events){return new FixtureCapacityAdapter(jdbc,events);}
        @Bean EventCapacityService capacity(EventCreationRepository events,ClubService clubs,AccessAuthorizer access,BusinessTime time,FixtureCapacityAdapter adapter){return new EventCapacityService(events,clubs,access,time,List.of(adapter));}
        @Bean BusinessTime time(){return new BusinessTime(Clock.fixed(NOW,ZoneOffset.UTC));}
        @Bean ObjectMapper mapper(){return new ObjectMapper().findAndRegisterModules();}
        @Bean EventReviewRepository reviewRepository(JdbcTemplate jdbc){return new EventReviewRepository(jdbc);}
        @Bean EventReviewService reviews(EventCreationRepository events,EventReviewRepository reviews,AccessAuthorizer access,BusinessTime time,ObjectMapper mapper){return new EventReviewService(events,reviews,null,access,time,mapper);}
        @Bean EventCancellationService service(EventCreationRepository events,ProbeCancellationRepository audits,EventReviewService reviews,ObjectProvider<EventCancellationRegistrationPort> adapters,AccessAuthorizer access,BusinessTime time,ObjectMapper mapper){return new EventCancellationService(events,audits,reviews,adapters,access,time,mapper);}
        @Bean StudentEventQueryRepository studentQueries(JdbcTemplate jdbc){return new StudentEventQueryRepository(jdbc);}
        @Bean StudentEventQueryService studentQueryService(StudentEventQueryRepository queries,AccessAuthorizer access,BusinessTime time){return new StudentEventQueryService(queries,access,time);}
    }
    @BeforeAll static void setup(){
        String url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
        if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("Only isolated local test database allowed");
        context=new AnnotationConfigApplicationContext(Config.class);jdbc=context.getBean(JdbcTemplate.class);
        assertTrue(jdbc.queryForObject("SELECT VERSION()",String.class).startsWith("8.4."));
        var ds=context.getBean(DriverManagerDataSource.class);schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        observer=new JdbcTemplate(new DriverManagerDataSource(ds.getUrl().replace("/"+schema+"?","/performance_schema?")+"&connectTimeout=2000&socketTimeout=2000",System.getenv("CLUB_MANAGEMENT_OBSERVER_USER"),System.getenv("CLUB_MANAGEMENT_OBSERVER_PASSWORD")));observer.setQueryTimeout(2);
        Flyway.configure().dataSource(ds).load().migrate();
        jdbc.execute("CREATE TABLE cancellation_fixture(registration_id BIGINT PRIMARY KEY AUTO_INCREMENT,event_id BIGINT NOT NULL,status VARCHAR(32),reason TEXT) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE cancellation_fixture_history(history_id BIGINT PRIMARY KEY AUTO_INCREMENT,registration_id BIGINT,event_id BIGINT,previous_status VARCHAR(32),reason TEXT) ENGINE=InnoDB");
        service=context.getBean(EventCancellationService.class);events=context.getBean(EventCreationRepository.class);audits=context.getBean(ProbeCancellationRepository.class);adapter=context.getBean(FixtureAdapter.class);
        capacity=context.getBean(EventCapacityService.class);capacityAdapter=context.getBean(FixtureCapacityAdapter.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(java.sql.Connection.TRANSACTION_READ_COMMITTED);
        // Real controllers/services/MySQL with test principals, not a network or Session/CSRF acceptance test.
        queryMvc=MockMvcBuilders.standaloneSetup(
            new EventCancellationController(service,context.getBean(ObjectMapper.class),context.getBean(AccessAuthorizer.class)),
            new StudentEventQueryController(context.getBean(StudentEventQueryService.class)))
            .setControllerAdvice(new EventCreationExceptionHandler(),new StudentEventQueryExceptionHandler(),new SecurityExceptionHandler())
            .setMessageConverters(new StringHttpMessageConverter(StandardCharsets.UTF_8),new MappingJackson2HttpMessageConverter(context.getBean(ObjectMapper.class))).build();
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void reset(){
        audits.failResult=false;adapter.reset();capacityAdapter.promotionCalls=0;
        for(String table:List.of("cancellation_fixture_history","cancellation_fixture","event_cancellation_history","event_review_history","club_organizer","club_event","club","app_user")) {
            if(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?",Integer.class,table)>0)jdbc.update("DELETE FROM "+table);
        }
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES ('admin',?,'ADMIN')",new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(java.util.UUID.randomUUID().toString()));adminId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='admin'",Long.class);
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT 'query_student',password_hash,'STUDENT' FROM app_user WHERE user_id=?",adminId);
        studentId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='query_student'",Long.class);
        jdbc.update("INSERT INTO club(name,status) VALUES ('Fixture club','DISABLED')");clubId=jdbc.queryForObject("SELECT club_id FROM club WHERE name='Fixture club'",Long.class);
    }
    static <T>T asAdmin(Supplier<T> action){
        var previous=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var principal=new AuthenticatedUser(adminId,"admin","",UserRole.ADMIN,AccountStatus.ACTIVE);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(previous);}
    }
    long event(){jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed) VALUES (?,'Fixture','text','L','2020-01-03','2020-01-02',3,'2020-01-01','PUBLISHED',TRUE)",clubId);return jdbc.queryForObject("SELECT MAX(event_id) FROM club_event",Long.class);}
    JsonNode reason(String value){return context.getBean(ObjectMapper.class).createObjectNode().put("reason",value);}
    EventCancellationService.Detail detail(long id){return asAdmin(()->service.read(id));}
    EventCancellationService.Detail cancel(long id,String reason,String token){return asAdmin(()->service.cancel(id,reason(reason),token));}
    long count(String table,long id){return jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE event_id=?",Long.class,id);}
    void seed(long id){for(String status:List.of("EFFECTIVE","PROMOTED","WAITLISTED","STUDENT_CANCELLED"))jdbc.update("INSERT INTO cancellation_fixture(event_id,status,reason) VALUES (?,?,?)",id,status,"original student reason");}
    ResultActions requestAs(UserRole role,MockHttpServletRequestBuilder request)throws Exception {
        var security=org.springframework.security.core.context.SecurityContextHolder.getContext();var previous=security.getAuthentication();
        var principal=new AuthenticatedUser(role==UserRole.ADMIN?adminId:studentId,"test-principal","",role,AccountStatus.ACTIVE);
        security.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return queryMvc.perform(request);}finally{security.setAuthentication(previous);}
    }
    MockHttpServletRequestBuilder cancellationRequest(long id,String publicReason,String token)throws Exception {
        return post("/api/admin/event-cancellations/"+id+"/cancel").header("If-Match",token).contentType("application/json")
            .content(context.getBean(ObjectMapper.class).writeValueAsString(Map.of("reason",publicReason)));
    }
    long[] publicQueryPair(){
        long target=event(),control=event();
        jdbc.update("UPDATE club_event SET starts_at='2030-01-03' WHERE event_id IN (?,?)",target,control);
        jdbc.update("UPDATE club_event SET title='取消联调目标',deadline='2030-01-02',registration_closed=FALSE WHERE event_id=?",target);
        jdbc.update("UPDATE club_event SET title='保留公开对照' WHERE event_id=?",control);
        seed(target);return new long[]{target,control};
    }
    void assertPublicVisibility(long target,long control,boolean visible)throws Exception {
        var mapper=context.getBean(ObjectMapper.class);
        var list=requestAs(UserRole.STUDENT,get("/api/student/events").param("page","0").param("size","50"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(visible?2:1))
            .andExpect(jsonPath("$.totalPages").value(1)).andReturn().getResponse().getContentAsString();
        var ids=new HashSet<String>();for(var item:mapper.readTree(list).get("items"))ids.add(item.get("eventId").textValue());
        assertEquals(visible?Set.of(Long.toString(target),Long.toString(control)):Set.of(Long.toString(control)),ids);
        requestAs(UserRole.STUDENT,get("/api/student/events").param("page","0").param("size","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(visible?2:1))
            .andExpect(jsonPath("$.totalPages").value(visible?2:1))
            .andExpect(jsonPath("$.items[0].eventId").value(Long.toString(visible?target:control)));
        var next=requestAs(UserRole.STUDENT,get("/api/student/events").param("page","1").param("size","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(visible?2:1))
            .andExpect(jsonPath("$.totalPages").value(visible?2:1))
            .andExpect(jsonPath("$.items.length()").value(visible?1:0));
        if(visible)next.andExpect(jsonPath("$.items[0].eventId").value(Long.toString(control)));
        var clubList=requestAs(UserRole.STUDENT,get("/api/student/events").param("keyword","Fixture club"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(visible?2:1))
            .andReturn().getResponse().getContentAsString();
        var clubIds=new HashSet<String>();for(var item:mapper.readTree(clubList).get("items"))clubIds.add(item.get("eventId").textValue());
        assertEquals(ids,clubIds,"Club-name search must apply the same lifecycle filter as the public list");
        requestAs(UserRole.STUDENT,get("/api/student/events").param("keyword","取消联调目标"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(visible?1:0))
            .andExpect(jsonPath("$.items.length()").value(visible?1:0));
        requestAs(UserRole.STUDENT,get("/api/student/events").param("keyword","保留公开对照"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].eventId").value(Long.toString(control)));
        requestAs(UserRole.STUDENT,get("/api/student/events/"+control)).andExpect(status().isOk())
            .andExpect(jsonPath("$.eventId").value(Long.toString(control)));
        var detail=requestAs(UserRole.STUDENT,get("/api/student/events/"+target));
        if(visible)detail.andExpect(status().isOk()).andExpect(jsonPath("$.eventId").value(Long.toString(target)));
        else {
            String hidden=detail.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();
            String absent=requestAs(UserRole.STUDENT,get("/api/student/events/9223372036854775807"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
            assertEquals(absent,hidden,"Cancelled detail must be indistinguishable from an absent activity");
        }
    }
    @Test void committedCancellationHidesListSearchAndDetailWithoutHidingOtherEvents()throws Exception {
        var pair=publicQueryPair();long id=pair[0],control=pair[1];assertPublicVisibility(id,control,true);
        String token=detail(id).cancellationToken();
        requestAs(UserRole.ADMIN,cancellationRequest(id,"原公开原因",token)).andExpect(status().isOk())
            .andExpect(jsonPath("$.event.lifecycle").value("CANCELLED"))
            .andExpect(jsonPath("$.cancellation.publicReason").value("原公开原因"));
        assertPublicVisibility(id,control,false);
        requestAs(UserRole.ADMIN,cancellationRequest(id,"不能覆盖的重复原因",token)).andExpect(status().isOk())
            .andExpect(jsonPath("$.cancellation.publicReason").value("原公开原因"));
        assertPublicVisibility(id,control,false);assertEquals(1,count("event_cancellation_history",id));
        assertEquals(3,count("cancellation_fixture_history",id));
    }
    @Test void rollbackAfterFixtureInvalidationPreservesListSearchAndDetail()throws Exception {
        var pair=publicQueryPair();long id=pair[0],control=pair[1];assertPublicVisibility(id,control,true);
        var originalRegistrations=jdbc.queryForList("SELECT registration_id,status,reason FROM cancellation_fixture WHERE event_id=? ORDER BY registration_id",id);
        String token=detail(id).cancellationToken();adapter.setFailure(true);
        try {
            var failure=assertThrows(jakarta.servlet.ServletException.class,
                ()->requestAs(UserRole.ADMIN,cancellationRequest(id,"必须回滚",token)));
            assertInstanceOf(IllegalStateException.class,failure.getCause());
            assertEquals("fixture invalidation failure",failure.getCause().getMessage());
        }finally{adapter.setFailure(false);}
        assertPublicVisibility(id,control,true);assertEquals("PUBLISHED",detail(id).event().lifecycle());
        assertEquals(0,count("event_cancellation_history",id));assertEquals(0,count("cancellation_fixture_history",id));
        assertEquals(originalRegistrations,jdbc.queryForList("SELECT registration_id,status,reason FROM cancellation_fixture WHERE event_id=? ORDER BY registration_id",id));
        assertEquals(4,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND reason='original student reason'",Integer.class,id));
    }
    @Test void cancelKeepsHistoryAndOriginalStudentCancellationAtDisabledClosedExpiredEvent(){
        long id=event();seed(id);var before=detail(id);var done=cancel(id," \u0085公开原因😀\u3000 ",before.cancellationToken());
        assertEquals("CANCELLED",done.event().lifecycle());assertEquals("公开原因😀",done.event().publicCancellationReason());assertEquals("CANCEL",done.cancellation().action());assertEquals(Long.toString(adminId),done.cancellation().actorUserId());assertEquals(NOW,done.cancellation().cancelledAt());assertTrue(done.cancellation().snapshot().contains("PUBLISHED"));
        assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND status='EVENT_CANCELLED'",Integer.class,id));
        assertEquals("original student reason",jdbc.queryForObject("SELECT reason FROM cancellation_fixture WHERE event_id=? AND status='STUDENT_CANCELLED'",String.class,id));assertEquals(3,count("cancellation_fixture_history",id));assertEquals(1,count("event_cancellation_history",id));assertTrue(adapter.connection()>0);
        assertEquals(done,cancel(id,"replacement",before.cancellationToken()));assertEquals(1,count("event_cancellation_history",id));assertEquals(3,count("cancellation_fixture_history",id));
        assertTrue(new EventLifecycle("CANCELLED").cancelledForRegistration());assertTrue(asAdmin(()->service.published(0)).isEmpty());
    }
    EventCancellationService withAdapters(int count){
        var factory=new StaticListableBeanFactory();for(int i=0;i<count;i++)factory.addBean("fixture"+i,adapter);
        return new EventCancellationService(events,audits,context.getBean(EventReviewService.class),factory.getBeanProvider(EventCancellationRegistrationPort.class),context.getBean(AccessAuthorizer.class),context.getBean(BusinessTime.class),context.getBean(ObjectMapper.class));
    }
    @Test void missingAndAmbiguousAdapterAreZeroWriteButRepeatNeedsNone(){
        long id=event();seed(id);var before=detail(id);
        for(int n:List.of(0,2)){
            var failure=assertThrows(EventCancellationFailure.class,()->asAdmin(()->tx.execute(status->withAdapters(n).cancel(id,reason("x"),before.cancellationToken()))));assertEquals("EVENT_CANCELLATION_DEPENDENCY_NOT_READY",failure.code());assertEquals(before,detail(id));assertEquals(0,count("event_cancellation_history",id));assertEquals(0,count("cancellation_fixture_history",id));
        }
        var done=cancel(id,"first",before.cancellationToken());assertEquals(done,asAdmin(()->tx.execute(status->withAdapters(0).cancel(id,reason("new"),"stale"))));
    }
    @Test void everyFailurePhaseRollsBackAllActivityRegistrationAndAuditWrites(){
        for(String phase:List.of("activity","registration","audit","result")){
            long id=event();seed(id);var before=detail(id);
            if(phase.equals("activity"))jdbc.execute("CREATE TRIGGER cancellation_fail_activity BEFORE UPDATE ON club_event FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture activity failure'");
            if(phase.equals("audit"))jdbc.execute("CREATE TRIGGER cancellation_fail_audit BEFORE INSERT ON event_cancellation_history FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture audit failure'");
            adapter.setFailure(phase.equals("registration"));audits.failResult=phase.equals("result");
            try {assertThrows(RuntimeException.class,()->cancel(id,"must rollback",before.cancellationToken()));}
            finally {if(phase.equals("activity"))jdbc.execute("DROP TRIGGER cancellation_fail_activity");if(phase.equals("audit"))jdbc.execute("DROP TRIGGER cancellation_fail_audit");adapter.setFailure(false);audits.failResult=false;}
            assertEquals(before,detail(id),phase);assertEquals(0,count("event_cancellation_history",id),phase);assertEquals(0,count("cancellation_fixture_history",id),phase);assertEquals(4,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND reason='original student reason'",Integer.class,id),phase);
        }
    }
    @Test void fullUnicodeReasonBoundaryPersistsInBothActivityAndAuditWithoutTruncation(){
        assertEquals(1000,jdbc.queryForObject("SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='club_event' AND column_name='public_cancellation_reason'",Integer.class));
        for(String character:List.of("文","😀")){
            long id=event();var before=detail(id);String allowed=character.repeat(1000);
            assertThrows(EventInputFailure.class,()->cancel(id,allowed+character,before.cancellationToken()));
            assertEquals(before,detail(id));assertEquals(0,count("event_cancellation_history",id));
            var done=cancel(id," \u0085"+allowed+"\u3000 ",before.cancellationToken());
            assertEquals(allowed,done.event().publicCancellationReason());assertEquals(allowed,done.cancellation().publicReason());
            assertEquals(1000,jdbc.queryForObject("SELECT CHAR_LENGTH(public_cancellation_reason) FROM club_event WHERE event_id=?",Integer.class,id));
            assertEquals(character.equals("😀")?4000:3000,jdbc.queryForObject("SELECT OCTET_LENGTH(public_cancellation_reason) FROM club_event WHERE event_id=?",Integer.class,id));
            assertThrows(EventInputFailure.class,()->cancel(id,allowed+character,done.cancellationToken()));
            assertEquals(done,detail(id));assertEquals(1,count("event_cancellation_history",id));
        }
    }
    @Test void transactionConnectionAndIsolationGuards(){
        long id=event();assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->events.lock(id));
        for(boolean readOnly:List.of(false,true)){
            var wrong=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));wrong.setReadOnly(readOnly);wrong.setIsolationLevel(readOnly?java.sql.Connection.TRANSACTION_READ_COMMITTED:java.sql.Connection.TRANSACTION_REPEATABLE_READ);
            assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->wrong.execute(status->events.lock(id)));
        }
        tx.execute(status->{assertEquals(connectionId(),events.requireWriteTransaction());return null;});
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,()->adapter.invalidate(id,adminId,NOW,"x"));
    }
    @Test void snapshotsIncludeReviewAndContentAndUnknownStatesFail(){
        long id=event();var before=detail(id);jdbc.update("UPDATE club_event SET title='changed' WHERE event_id=?",id);
        assertThrows(EventCancellationFailure.class,()->cancel(id,"old",before.cancellationToken()));var newer=detail(id);assertNotEquals(before.cancellationToken(),newer.cancellationToken());
        jdbc.update("INSERT INTO event_review_history(event_id,actor_user_id,reviewed_at,action,opinion,snapshot) VALUES (?,?,'2029-01-01','APPROVE','review changed','{}')",id,adminId);
        assertThrows(EventCancellationFailure.class,()->cancel(id,"old review",newer.cancellationToken()));
        for(String lifecycle:List.of("PENDING_REVIEW","REJECTED","UNKNOWN")){jdbc.update("UPDATE club_event SET lifecycle=? WHERE event_id=?",lifecycle,id);assertThrows(EventCancellationFailure.class,()->cancel(id,"state",detail(id).cancellationToken()));}
        assertEquals(0,count("event_cancellation_history",id));
    }
    @Test void listPagesAreStableNonlockingAndOnlyPublished()throws Exception {
        var ids=new ArrayList<Long>();for(int i=0;i<101;i++)ids.add(event());
        var first=asAdmin(()->service.published(0));assertEquals(ids.subList(0,100).stream().map(String::valueOf).toList(),first.stream().map(ManagerEventController.EventView::eventId).toList());assertEquals(1,asAdmin(()->service.published(ids.get(99))).size());
        var pool=Executors.newSingleThreadExecutor();try{tx.execute(status->{events.lock(ids.get(0));var pending=pool.submit(()->asAdmin(()->service.published(0)));try{assertEquals(100,pending.get(5,TimeUnit.SECONDS).size());}catch(Exception e){throw new AssertionError(e);}return null;});}finally{stop(pool);}
    }
    Object fixtureRegister(long id){return tx.execute(status->{var locked=events.lock(id).orElseThrow();if(locked.lifecycle().equals("CANCELLED"))throw new EventCancellationFailure("EVENT_CONFLICT","cancelled");jdbc.update("INSERT INTO cancellation_fixture(event_id,status) VALUES (?,'EFFECTIVE')",id);return "registered";});}
    @Test void registrationAndCancellationSerializeInBothRealActivityLockOrders()throws Exception {
        for(boolean cancellationFirst:List.of(true,false)){
            long id=event();var before=detail(id);var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
            try {
                tx.execute(status->{
                    if(cancellationFirst)cancel(id,"cancel first",before.cancellationToken());else fixtureRegister(id);
                    long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->cancellationFirst?fixtureRegister(id):cancel(id,"registered first",before.cancellationToken()));
                    confirmLockWait(cancellationFirst?"cancel-before-registration":"registration-before-cancel",owner,connection,pending[0],"club_event",id);return null;
                });
                if(cancellationFirst)assertInstanceOf(EventCancellationFailure.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());else pending[0].get(10,TimeUnit.SECONDS);
                assertEquals("CANCELLED",detail(id).event().lifecycle());assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND status IN ('EFFECTIVE','PROMOTED','WAITLISTED')",Integer.class,id));assertEquals(cancellationFirst?0:1,count("cancellation_fixture_history",id));
            }finally{stop(pool);}
        }
    }
    @Test void concurrentDifferentReasonsNeverOverwriteWinner()throws Exception {
        long id=event();seed(id);var before=detail(id);var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            var winner=tx.execute(status->{var result=cancel(id,"winner",before.cancellationToken());long owner=connectionId();pending[0]=submitWaiting(pool,connection,()->cancel(id,"loser",before.cancellationToken()));confirmLockWait("cancel-before-cancel",owner,connection,pending[0],"club_event",id);return result;});
            assertEquals(winner,pending[0].get(10,TimeUnit.SECONDS));assertEquals("winner",detail(id).cancellation().publicReason());assertEquals(1,count("event_cancellation_history",id));assertEquals(3,count("cancellation_fixture_history",id));
        }finally{stop(pool);}
    }
    long capacityReadyEvent(){
        jdbc.update("INSERT INTO app_user(username,password_hash,role_code) SELECT 'capacity_manager',password_hash,'CLUB_MANAGER' FROM app_user WHERE user_id=?",adminId);
        managerId=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username='capacity_manager'",Long.class);
        var clubs=context.getBean(ClubService.class);
        clubId=clubs.create("Capacity competition club","").clubId();clubs.assign(managerId,clubId);
        long id=event();
        jdbc.update("UPDATE club_event SET starts_at='2030-01-03',deadline='2030-01-02',registration_closed=FALSE WHERE event_id=?",id);
        seed(id);return id;
    }
    static <T>T asManager(Supplier<T> action){
        var security=org.springframework.security.core.context.SecurityContextHolder.getContext();var previous=security.getAuthentication();
        var principal=new AuthenticatedUser(managerId,"capacity_manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);
        security.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try{return action.get();}finally{security.setAuthentication(previous);}
    }
    EventCapacityService.Snapshot adjust(long id,String token){
        return asManager(()->capacity.adjust(id,context.getBean(ObjectMapper.class).createObjectNode().put("capacity",5),token));
    }
    List<Map<String,Object>> fixtureSnapshot(long id){return jdbc.queryForList("SELECT registration_id,status,reason FROM cancellation_fixture WHERE event_id=? ORDER BY registration_id",id);}
    @Test void cancellationBeforeCapacityRejectsWaitingAdjustmentWithoutCapacityOrPromotionWrites()throws Exception {
        long id=capacityReadyEvent();var before=detail(id);var ready=asManager(()->capacity.read(id));
        assertTrue(ready.adjustable());assertEquals(2,ready.occupied());
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            var cancelled=tx.execute(status->{
                var result=cancel(id,"cancel before capacity",before.cancellationToken());
                pending[0]=submitWaiting(pool,connection,()->adjust(id,ready.event().editToken()));
                confirmLockWait("cancel-before-capacity",connectionId(),connection,pending[0],"club_event",id);return result;
            });
            var registrations=fixtureSnapshot(id);
            var history=jdbc.queryForList("SELECT * FROM cancellation_fixture_history WHERE event_id=? ORDER BY history_id",id);
            var failure=assertInstanceOf(EventCapacityService.Failure.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
            assertEquals("EVENT_CAPACITY_CONFLICT",failure.code());assertEquals(cancelled,detail(id));
            assertEquals(3,detail(id).event().capacity());assertEquals(0,capacityAdapter.promotionCalls);
            assertEquals(registrations,fixtureSnapshot(id));assertEquals(history,jdbc.queryForList("SELECT * FROM cancellation_fixture_history WHERE event_id=? ORDER BY history_id",id));
            assertEquals(3,count("cancellation_fixture_history",id));assertEquals(1,count("event_cancellation_history",id));
            assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND status='EVENT_CANCELLED'",Integer.class,id));
        }finally{stop(pool);}
    }
    @Test void capacityBeforeCancellationInvalidatesOldTokenAndRefreshedCancellationPreservesNewCapacity()throws Exception {
        long id=capacityReadyEvent();var before=detail(id);var ready=asManager(()->capacity.read(id));
        assertTrue(ready.adjustable());assertEquals(2,ready.occupied());
        var pool=Executors.newSingleThreadExecutor();var connection=new CompletableFuture<Long>();Future<?>[] pending=new Future<?>[1];
        try {
            var adjusted=tx.execute(status->{
                var result=adjust(id,ready.event().editToken());
                pending[0]=submitWaiting(pool,connection,()->cancel(id,"old cancellation",before.cancellationToken()));
                confirmLockWait("capacity-before-cancel",connectionId(),connection,pending[0],"club_event",id);return result;
            });
            var failure=assertInstanceOf(EventCancellationFailure.class,assertThrows(ExecutionException.class,()->pending[0].get(10,TimeUnit.SECONDS)).getCause());
            assertEquals("EVENT_CONFLICT",failure.code());assertEquals(5,adjusted.event().capacity());assertEquals(3,adjusted.occupied());assertEquals(1,capacityAdapter.promotionCalls);
            var refreshed=detail(id);assertEquals("PUBLISHED",refreshed.event().lifecycle());assertEquals(adjusted.event(),refreshed.event());assertNotEquals(before.cancellationToken(),refreshed.cancellationToken());
            assertEquals(0,count("event_cancellation_history",id));assertEquals(1,count("cancellation_fixture_history",id));
            assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND status='PROMOTED'",Integer.class,id));
            var cancelled=cancel(id,"refreshed cancellation",refreshed.cancellationToken());
            assertEquals("CANCELLED",cancelled.event().lifecycle());assertEquals(5,cancelled.event().capacity());assertEquals("refreshed cancellation",cancelled.cancellation().publicReason());
            assertEquals(1,capacityAdapter.promotionCalls);assertEquals(1,count("event_cancellation_history",id));assertEquals(4,count("cancellation_fixture_history",id));
            assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM cancellation_fixture WHERE event_id=? AND status='EVENT_CANCELLED' AND reason='refreshed cancellation'",Integer.class,id));
            assertEquals("original student reason",jdbc.queryForObject("SELECT reason FROM cancellation_fixture WHERE event_id=? AND status='STUDENT_CANCELLED'",String.class,id));
            assertEquals(cancelled,cancel(id,"repeat must not overwrite",refreshed.cancellationToken()));
            assertEquals(1,count("event_cancellation_history",id));assertEquals(4,count("cancellation_fixture_history",id));
        }finally{stop(pool);}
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
                    System.out.println("EVENT_CANCELLATION_LOCK_WAIT_EVIDENCE="+new ObjectMapper().writeValueAsString(evidence));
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
