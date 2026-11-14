package cn.edu.club.registration;
import cn.edu.club.registration.persistence.EventInvalidationReader;
import java.sql.Connection;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
@EnabledIfEnvironmentVariable(named="EVENT_CANCELLATION_MYSQL_TEST",matches="true")
class EventInvalidationReaderMySqlTest {
 static JdbcTemplate jdbc; static TransactionTemplate tx; static EventInvalidationReader reader;
 @BeforeAll static void setup(){
  var url=System.getenv("CLUB_MANAGEMENT_TEST_URL");
  if(url==null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/b_club_management_[0-9a-f]{12}\\?.*"))throw new IllegalArgumentException("隔离库限定");
  var ds=new DriverManagerDataSource(url,System.getenv("CLUB_MANAGEMENT_TEST_USER"),System.getenv("CLUB_MANAGEMENT_TEST_PASSWORD"));
  Flyway.configure().dataSource(ds).load().migrate(); jdbc=new JdbcTemplate(ds); reader=new EventInvalidationReader(jdbc);
  tx=new TransactionTemplate(new DataSourceTransactionManager(ds));tx.setIsolationLevel(Connection.TRANSACTION_READ_COMMITTED);
  jdbc.update("INSERT INTO club(club_id,name) VALUES(1,'reader-test')");
  jdbc.update("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity) VALUES(1,1,'PUBLISHED','2030-01-01',10)");
  int id=0;for(String state:List.of("EFFECTIVE","PROMOTED","WAITLISTED","CANCELLED","EVENT_INVALIDATED")){
   id++;jdbc.update("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES(?,?,?,'STUDENT')",id,"s"+id,"$2a$"+"x".repeat(56));
   jdbc.update("INSERT INTO registration_current(registration_id,event_id,user_id,round_no,version_no,state,registered_at,wait_seq) VALUES(?,1,?,3,7,?,'2029-01-01',?)",id,id,state,state.equals("WAITLISTED")?9:null);
  }
 }
 @Test void mixedSelectionUsesStableIdentityOrderAndDoesNotWrite(){tx.executeWithoutResult(s->{jdbc.queryForObject("SELECT event_id FROM club_event WHERE event_id=1 FOR UPDATE",Long.class);assertEquals(List.of(1L,2L,3L),reader.lockParticipating(1).stream().map(x->x.id()).toList());});assertEquals(5,jdbc.queryForObject("SELECT COUNT(*) FROM registration_current",Integer.class));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM registration_history",Integer.class));}
 @Test void transactionBoundaryRejects(){assertThrows(IllegalStateException.class,()->reader.lockParticipating(1));var ro=new TransactionTemplate(tx.getTransactionManager());ro.setIsolationLevel(Connection.TRANSACTION_READ_COMMITTED);ro.setReadOnly(true);ro.executeWithoutResult(s->assertThrows(IllegalStateException.class,()->reader.lockParticipating(1))); var original=(DriverManagerDataSource)jdbc.getDataSource(); var other=new DriverManagerDataSource(original.getUrl(),original.getUsername(),original.getPassword()); var wrong=new TransactionTemplate(new DataSourceTransactionManager(other));wrong.setIsolationLevel(Connection.TRANSACTION_READ_COMMITTED);wrong.executeWithoutResult(s->assertThrows(IllegalStateException.class,()->reader.lockParticipating(1)));}
 @Test void residualCheckDistinguishesZeroAndPresent(){String sql="SELECT COUNT(*) FROM registration_current r JOIN club_event e ON e.event_id=r.event_id WHERE e.lifecycle='CANCELLED' AND r.state IN ('EFFECTIVE','PROMOTED','WAITLISTED')";assertEquals(0,jdbc.queryForObject(sql,Integer.class));try{jdbc.update("UPDATE club_event SET lifecycle='CANCELLED' WHERE event_id=1");assertEquals(3,jdbc.queryForObject(sql,Integer.class));}finally{jdbc.update("UPDATE club_event SET lifecycle='PUBLISHED' WHERE event_id=1");}}
}

