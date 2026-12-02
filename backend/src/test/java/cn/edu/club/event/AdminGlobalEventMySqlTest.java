package cn.edu.club.event;

import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="ADMIN_GLOBAL_EVENT_MYSQL_TEST", matches="true")
class AdminGlobalEventMySqlTest {
 static JdbcTemplate jdbc; static AdminGlobalEventService service; static long activeClub,disabledClub;
 @BeforeAll static void setup(){String url=value("ADMIN_GLOBAL_EVENT_TEST_URL");if(url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/a_admin_global_event_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("仅允许本机隔离测试库");var ds=new DriverManagerDataSource(url,value("ADMIN_GLOBAL_EVENT_TEST_USER"),value("ADMIN_GLOBAL_EVENT_TEST_PASSWORD"));Flyway.configure().dataSource(ds).load().migrate();jdbc=new JdbcTemplate(ds);service=new AdminGlobalEventService(new AdminGlobalEventRepository(jdbc),new AccessAuthorizer(new CurrentUserProvider()),new BusinessTime(Clock.systemUTC()));jdbc.update("INSERT INTO club(name,status) VALUES ('Café 社团','ACTIVE'),('停用社团','DISABLED')");activeClub=jdbc.queryForObject("SELECT club_id FROM club WHERE status='ACTIVE'",Long.class);disabledClub=jdbc.queryForObject("SELECT club_id FROM club WHERE status='DISABLED'",Long.class);event(activeClub,"PENDING_REVIEW","Alpha %_!",false);event(disabledClub,"FUTURE_STATE","跨社团",true);for(int i=0;i<105;i++)event(activeClub,"PUBLISHED","分页"+i,false);var principal=new AuthenticatedUser(1,"admin","",UserRole.ADMIN,AccountStatus.ACTIVE);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));}
 static String value(String name){String v=System.getenv(name);return v==null?System.getProperty(name):v;}
 static long event(long club,String lifecycle,String title,boolean closed){jdbc.update("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed,public_cancellation_reason) VALUES (?,?,?,?,?,?,?,?,?,?,?)",club,title,"正文",null,null,Timestamp.valueOf("2030-01-02 00:00:00.123"),3,Timestamp.valueOf("2029-01-01 00:00:00.000"),lifecycle,closed,lifecycle.equals("FUTURE_STATE")?"原因":null);return jdbc.queryForObject("SELECT MAX(event_id) FROM club_event",Long.class);}
 @AfterAll static void close(){SecurityContextHolder.clearContext();}
 @Test void seesDisabledClubUnknownLifecycleAndNullableFields(){var rows=service.find(null,null,null,null,null);assertTrue(rows.stream().anyMatch(r->r.clubStatus().equals("DISABLED")&&r.lifecycle().equals("FUTURE_STATE")));var target=rows.stream().filter(r->r.lifecycle().equals("FUTURE_STATE")).findFirst().orElseThrow();var detail=service.read(target.eventId());assertNull(detail.startsAt());assertNull(detail.location());assertEquals("原因",detail.publicCancellationReason());}
 @Test void filtersAndPaginatesByNumericId(){var first=service.find(null,null,"PUBLISHED",null,"0");assertEquals(100,first.size());assertTrue(first.stream().map(r->Long.parseLong(r.eventId())).reduce((a,b)->{assertTrue(a<b);return b;}).isPresent());var second=service.find(null,null,"PUBLISHED",null,first.get(99).eventId());assertEquals(5,second.size());assertThrows(AdminGlobalEventQueryFailure.class,()->service.find(null,null,"PUBLISHED ",null,"0"));assertTrue(new AdminGlobalEventRepository(jdbc).find(null,null,"PUBLISHED ",null,0).isEmpty());assertEquals(1,service.find(" %_! ",null,null,null,null).size());assertEquals(100,service.find("CAFÉ",null,null,null,null).size());assertTrue(service.find("cafe",null,null,null,null).isEmpty());assertEquals(1,service.find("停用社团",null,null,null,null).size());assertEquals(1,service.find(null,Long.toString(disabledClub),"FUTURE_STATE","true",null).size());}
 @Test void queriesAreReadOnly(){var before=jdbc.queryForList("SELECT event_id,club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed,public_cancellation_reason FROM club_event ORDER BY event_id");service.find(null,null,null,null,null);service.read(jdbc.queryForObject("SELECT MIN(event_id) FROM club_event",String.class));assertEquals(before,jdbc.queryForList("SELECT event_id,club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed,public_cancellation_reason FROM club_event ORDER BY event_id"));}
}
