package cn.edu.club.event;

import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="STUDENT_EVENT_MYSQL_TEST",matches="true")
class StudentEventQueryMySqlTest {
 static DriverManagerDataSource dataSource; static JdbcTemplate jdbc; static StudentEventQueryRepository repository;
 static StudentEventQueryService service; static long activeClub,disabledClub,visibleEvent,disabledClubEvent;
 static final Instant NOW=Instant.parse("2030-01-01T00:00:00.000Z");
 @BeforeAll static void setup(){
  String url=value("STUDENT_EVENT_TEST_URL");
  if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/a_student_event_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许本机隔离测试库");
  dataSource=new DriverManagerDataSource(url,value("STUDENT_EVENT_TEST_USER"),value("STUDENT_EVENT_TEST_PASSWORD"));
  Flyway.configure().dataSource(dataSource).load().migrate();jdbc=new JdbcTemplate(dataSource);repository=new StudentEventQueryRepository(jdbc);
  var access=new AccessAuthorizer(new CurrentUserProvider());service=new StudentEventQueryService(repository,access,new BusinessTime(Clock.fixed(NOW,ZoneOffset.UTC)));
  jdbc.update("INSERT INTO club(name,status) VALUES ('查询测试启用','ACTIVE'),('查询测试停用','DISABLED')");
  activeClub=jdbc.queryForObject("SELECT club_id FROM club WHERE name='查询测试启用'",Long.class);disabledClub=jdbc.queryForObject("SELECT club_id FROM club WHERE name='查询测试停用'",Long.class);
  visibleEvent=event(activeClub,"PUBLISHED","公开详情","内容",false,3);disabledClubEvent=event(disabledClub,"PUBLISHED","停用社团详情","内容",false,2);
  event(activeClub,"PENDING_REVIEW","待审核","内容",false,1);event(activeClub,"REJECTED","已驳回","内容",false,1);event(activeClub,"CANCELLED","已取消","内容",false,1);
  jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle) VALUES (?,?,?,?,?,?,?,?,?)",activeClub,"缺内容",null,"地点",Timestamp.valueOf("2030-01-03 00:00:00"),Timestamp.valueOf("2030-01-02 00:00:00"),1,Timestamp.valueOf("2030-01-01 00:00:00"),"PUBLISHED");
  for(int i=0;i<5;i++){String username="detail_user_"+i;jdbc.update("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,'STUDENT')",username,"$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy");long user=jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",Long.class,username);
   String state=List.of("EFFECTIVE","PROMOTED","WAITLISTED","CANCELLED","EVENT_INVALIDATED").get(i);jdbc.update("INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES (?,?,1,1,?,UTC_TIMESTAMP(3),?)",visibleEvent,user,state,state.equals("WAITLISTED")?1:null);}
  var principal=new AuthenticatedUser(1,"student","",UserRole.STUDENT,AccountStatus.ACTIVE);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
 }
 static String value(String name){String value=System.getenv(name);return value==null?System.getProperty(name):value;}
 static long event(long club,String lifecycle,String title,String content,boolean closed,int capacity){
  jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed) VALUES (?,?,?,?,?,?,?,?,?,?)",club,title,content,"地点",Timestamp.valueOf("2030-01-03 00:00:00"),Timestamp.valueOf("2030-01-02 00:00:00"),capacity,Timestamp.valueOf("2030-01-01 00:00:00"),lifecycle,closed);
  return jdbc.queryForObject("SELECT event_id FROM club_event WHERE title=?",Long.class,title);
 }
 @AfterAll static void close(){SecurityContextHolder.clearContext();}
 @Test void realAggregationCountsOnlyOccupiedStatesAndComputesRemaining(){
  var detail=service.read(visibleEvent);assertEquals(2,detail.occupiedCount());assertEquals(1,detail.remainingCapacity());assertEquals("OPEN",detail.registrationStatus());
 }
 @Test void persistedOpeningTimeControlsListAndDetail(){
  try {
   jdbc.update("UPDATE club_event SET registration_starts_at=? WHERE event_id=?",LocalDateTime.parse("2030-01-01T00:00:01"),visibleEvent);
   assertEquals("NOT_STARTED",service.read(visibleEvent).registrationStatus());
   assertEquals("2030-01-01T00:00:01.000Z",service.read(visibleEvent).registrationStartsAt());
   assertEquals("NOT_STARTED",service.find(null,null,null).items().stream().filter(item->item.eventId().equals(Long.toString(visibleEvent))).findFirst().orElseThrow().registrationStatus());
   jdbc.update("UPDATE club_event SET registration_starts_at=? WHERE event_id=?",LocalDateTime.parse("2030-01-01T00:00:00"),visibleEvent);
   assertEquals("OPEN",service.read(visibleEvent).registrationStatus());
  } finally { jdbc.update("UPDATE club_event SET registration_starts_at=NULL WHERE event_id=?",visibleEvent); }
 }
 @Test void emptyAndDisabledClubPublishedDetailsRemainVisible(){
  var detail=service.read(disabledClubEvent);assertEquals(0,detail.occupiedCount());assertEquals(2,detail.remainingCapacity());assertEquals("停用社团详情",detail.title());
 }
 @Test void hiddenLifecycleMissingAndIncompleteAllLookAbsent(){
  for(long id:jdbc.queryForList("SELECT event_id FROM club_event WHERE lifecycle<>'PUBLISHED' OR content IS NULL",Long.class))assertThrows(ResourceNotFoundException.class,()->service.read(id));
  assertThrows(ResourceNotFoundException.class,()->service.read(Long.MAX_VALUE));
 }
}
