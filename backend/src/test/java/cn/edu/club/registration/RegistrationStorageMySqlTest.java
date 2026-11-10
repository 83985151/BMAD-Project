package cn.edu.club.registration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.sql.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.TimeZone;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.HexFormat;
import static org.junit.jupiter.api.Assertions.*;

/** 仅验证真实隔离 MySQL 的结构，不代表业务服务或状态机已实现。 */
@EnabledIfEnvironmentVariable(named="REGISTRATION_STORAGE_MYSQL_TEST", matches="true")
class RegistrationStorageMySqlTest {
    static String url, user, password, database;
    Connection c;
    static Flyway flyway(String target) {
        var config=Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration");
        config.target(target == null ? "4" : target);
        return config.load();
    }
    @BeforeAll static void migrate() throws Exception {
        url=System.getenv("REGISTRATION_STORAGE_TEST_URL");
        assertNotNull(url);
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]{1,5}/c_registration_storage_[0-9a-f]{12}\\?.*"));
        database=url.substring(url.lastIndexOf('/')+1,url.indexOf('?'));
        user=System.getenv("REGISTRATION_STORAGE_TEST_USER");
        password=System.getenv("REGISTRATION_STORAGE_TEST_PASSWORD");
        try(Connection db=DriverManager.getConnection(url,user,password); Statement s=db.createStatement()) {
            try(ResultSet r=s.executeQuery("SELECT VERSION(), DATABASE()")) {r.next(); assertTrue(r.getString(1).startsWith("8.4."));assertEquals(database,r.getString(2));}
            try(ResultSet r=s.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()")) {r.next();assertEquals(0,r.getInt(1),"必须使用全新专用库");}
        }
        for(String target:new String[]{"1","2","3"}) assertEquals(1,flyway(target).migrate().migrationsExecuted);
        List<List<String>> usersBefore,eventsBefore;
        try(Connection db=DriverManager.getConnection(url,user,password);Statement s=db.createStatement()) {
            seed(s);usersBefore=snapshot(db,"app_user","user_id");eventsBefore=snapshot(db,"club_event","event_id");
        }
        assertEquals(1,flyway("4").migrate().migrationsExecuted);
        flyway(null).validate();
        try(Connection db=DriverManager.getConnection(url,user,password)) {
            assertEquals(usersBefore,snapshot(db,"app_user","user_id"));
            assertEquals(eventsBefore,snapshot(db,"club_event","event_id"));
        }
    }
    static void seed(Statement s) throws SQLException {
        // 固定合法长度摘要仅用于 DDL 夹具，不用于认证结论。
        String hash="$2a$"+"x".repeat(56);
        s.executeUpdate("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES (1,'probe1','"+hash+"','STUDENT'),(2,'probe2','"+hash+"','STUDENT')");
        s.executeUpdate("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity) VALUES (1,1,'PUBLISHED','2030-01-01',2),(2,1,'PUBLISHED','2030-01-01',2)");
    }
    @BeforeEach void setup() throws Exception {
        c=DriverManager.getConnection(url,user,password);
        assertEquals(database,c.getCatalog());
        try(Statement s=c.createStatement()) {for(String t:new String[]{"registration_request","registration_history","registration_current","registration_queue","club_event","app_user"})s.executeUpdate("DELETE FROM "+t);seed(s);}
    }
    @AfterEach void close() throws Exception {if(c!=null)c.close();}
    void sql(String sql) throws SQLException {try(Statement s=c.createStatement()){s.executeUpdate(sql);}}
    long count(String table) throws SQLException {try(Statement s=c.createStatement();ResultSet r=s.executeQuery("SELECT COUNT(*) FROM "+table)){r.next();return r.getLong(1);}}
    static List<List<String>> snapshot(Connection db,String table,String order) throws SQLException {
        List<List<String>> rows=new ArrayList<>();
        try(Statement st=db.createStatement();ResultSet r=st.executeQuery("SELECT * FROM "+table+" ORDER BY "+order)) {
            while(r.next()) {List<String> row=new ArrayList<>();for(int col=1;col<=r.getMetaData().getColumnCount();col++) {
                Object value=r.getObject(col);row.add(value instanceof byte[] bytes?HexFormat.of().formatHex(bytes):java.util.Objects.toString(value,null));
            }rows.add(row);}
        }return rows;
    }
    Map<String,List<List<String>>> storageSnapshot() throws SQLException {
        Map<String,List<List<String>>> result=new LinkedHashMap<>();
        result.put("current",snapshot(c,"registration_current","registration_id"));
        result.put("history",snapshot(c,"registration_history","history_id"));
        result.put("request",snapshot(c,"registration_request","user_id,event_id,action,request_id"));
        result.put("queue",snapshot(c,"registration_queue","event_id"));return result;
    }
    void rejects(int code,String sql) {SQLException e=assertThrows(SQLException.class,()->sql(sql));assertEquals(code,e.getErrorCode(),e.getMessage());}
    void current(int id,int event,int student,String state,String seq) throws SQLException {sql("INSERT INTO registration_current VALUES ("+id+","+event+","+student+",1,1,'"+state+"','2026-01-01',"+seq+")");}
    void request(String id,int round) throws SQLException {request(id,round,2);}
    void request(String id,int round,int previousVersion) throws SQLException {sql("INSERT INTO registration_request VALUES (1,1,'REGISTER',X'"+id+"','"+(round==1?"FIRST','ABSENT',NULL,NULL":"REAPPLY','CANCELLED',"+(round-1)+","+previousVersion)+",1,"+round+",'2026-01-01')");}
    void history() throws SQLException {history("REGISTER",null);}
    void history(String action,String from) throws SQLException {
        sql("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,wait_seq) SELECT registration_id,round_no,version_no,'"+action+"',"+(from==null?"NULL":"'"+from+"'")+",state,'2026-01-01 00:00:00.123',wait_seq FROM registration_current WHERE registration_id=1");
    }
    @Test void currentConstraints() throws Exception {
        current(1,1,1,"WAITLISTED","1");
        rejects(1062,"INSERT INTO registration_current VALUES(2,1,1,1,1,'EFFECTIVE',NOW(),NULL)");
        rejects(1062,"INSERT INTO registration_current VALUES(2,1,2,1,1,'WAITLISTED',NOW(),1)");
        current(3,2,1,"WAITLISTED","1");
        rejects(1452,"UPDATE registration_current SET user_id=999 WHERE registration_id=1");
        rejects(1452,"UPDATE registration_current SET event_id=999 WHERE registration_id=1");
        for(String change:new String[]{"round_no=0","version_no=0","state='bad'","state='EFFECTIVE '","wait_seq=0","wait_seq=NULL"}) rejects(3819,"UPDATE registration_current SET "+change+" WHERE registration_id=1");
        sql("UPDATE registration_current SET state='EFFECTIVE',wait_seq=NULL");current(4,1,2,"EFFECTIVE","NULL");
        rejects(1451,"DELETE FROM club_event WHERE event_id=1");rejects(1451,"DELETE FROM app_user WHERE user_id=1");
    }
    @Test void historyConstraints() throws Exception {
        current(1,1,1,"WAITLISTED","1");history();
        for(String change:new String[]{"round_no=0","version_after=0","wait_seq=0","action='bad'","action='REGISTER '","from_state='bad'","to_state='bad'"}) rejects(3819,"UPDATE registration_history SET "+change);
        rejects(1452,"UPDATE registration_history SET registration_id=999");rejects(1452,"UPDATE registration_history SET operator_user_id=999");
        sql("UPDATE registration_history SET operator_user_id=2");rejects(1451,"DELETE FROM app_user WHERE user_id=2");rejects(1451,"DELETE FROM registration_current WHERE registration_id=1");
    }
    @Test void requestConstraints() throws Exception {
        current(1,1,1,"EFFECTIVE","NULL");current(2,2,2,"EFFECTIVE","NULL");request("41",1);
        rejects(1452,"UPDATE registration_request SET registration_id=2");
        rejects(1062,"INSERT INTO registration_request SELECT * FROM registration_request");
        rejects(1062,"INSERT INTO registration_request SELECT user_id,event_id,action,X'42',intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request");
        for(String change:new String[]{"user_id=2","event_id=2","registration_id=999"})rejects(1452,"UPDATE registration_request SET "+change);
        for(String change:new String[]{"success_round=0","request_id=X''","action='REAPPLY'","intent_type='FIRST '","expected_state='CANCELLED'","expected_round=1","expected_version=1","intent_type='REAPPLY'"})rejects(3819,"UPDATE registration_request SET "+change);
        rejects(1451,"DELETE FROM registration_current WHERE registration_id=1");
    }
    @Test void queueConstraints() throws Exception {
        sql("INSERT INTO registration_queue(event_id) VALUES(1)");
        try(Statement st=c.createStatement();ResultSet r=st.executeQuery("SELECT last_seq FROM registration_queue WHERE event_id=1")){r.next();assertEquals(0,r.getLong(1));}
        rejects(1062,"INSERT INTO registration_queue VALUES(1,4)");rejects(3819,"UPDATE registration_queue SET last_seq=-1");rejects(1452,"INSERT INTO registration_queue VALUES(999,0)");rejects(1451,"DELETE FROM club_event WHERE event_id=1");
    }
    @Test void roundsRetainHistoryAndRequestsAndRepeatMigration() throws Exception {
        current(1,1,1,"WAITLISTED","1");history();request("41",1);
        sql("UPDATE registration_current SET state='PROMOTED',version_no=2 WHERE registration_id=1");history("PROMOTE","WAITLISTED");
        sql("UPDATE registration_current SET state='CANCELLED',version_no=3 WHERE registration_id=1");history("STUDENT_CANCEL","PROMOTED");
        for(int round=2;round<=3;round++) {
            int beforeVersion=round*2-1;
            sql("UPDATE registration_current SET round_no="+round+",version_no="+(beforeVersion+1)+",state='WAITLISTED',wait_seq="+round+",registered_at='2026-01-0"+round+"' WHERE registration_id=1");
            request("4"+round,round,beforeVersion);history("REAPPLY","CANCELLED");
            sql("UPDATE registration_current SET state='CANCELLED',version_no="+(beforeVersion+2)+" WHERE registration_id=1");history("STUDENT_CANCEL","WAITLISTED");
        }
        assertEquals(3,count("registration_request"));assertEquals(7,count("registration_history"));
        try(Statement st=c.createStatement();ResultSet r=st.executeQuery("SELECT round_no, COUNT(*) FROM registration_history GROUP BY round_no ORDER BY round_no")) {
            for(int round=1;round<=3;round++){assertTrue(r.next());assertEquals(round,r.getInt(1));assertEquals(round==1?3:2,r.getInt(2));}assertFalse(r.next());
        }
        try(Statement st=c.createStatement();ResultSet r=st.executeQuery("SELECT success_round FROM registration_request ORDER BY success_round")) {
            for(int round=1;round<=3;round++){assertTrue(r.next());assertEquals(round,r.getInt(1));}assertFalse(r.next());
        }
        sql("INSERT INTO registration_queue VALUES(1,3)");
        var before=storageSnapshot();
        assertEquals(0,flyway(null).migrate().migrationsExecuted);flyway(null).validate();
        assertEquals(before,storageSnapshot(),"重复迁移后四表全部字段应保持不变");
        assertEquals(3,count("registration_request"));assertEquals(7,count("registration_history"));
        assertEquals(1,count("registration_current"));
    }
    @Test void reapplicationConditionsRejectMissingNonpositiveAndNonprecedingSource() throws Exception {
        current(1,1,1,"WAITLISTED","2");sql("UPDATE registration_current SET round_no=2,version_no=3");request("42",2);
        for(String change:new String[]{"expected_round=NULL","expected_version=NULL","expected_round=0","expected_version=0","expected_round=-1","expected_version=-1","expected_round=2","expected_round=3","expected_state='ABSENT'","intent_type='FIRST'"})
            rejects(3819,"UPDATE registration_request SET "+change);
        assertEquals(1,count("registration_request"));
    }
    @Test void activityCancellationCanStoreInvalidationWithoutDroppingQueueKeys() throws Exception {
        current(1,1,1,"EFFECTIVE","NULL");current(2,1,2,"PROMOTED","1");current(3,2,1,"WAITLISTED","1");
        // 仅SQL夹具，不代表B取消服务或审计入口已经集成。
        sql("UPDATE club_event SET lifecycle='CANCELLED'");
        sql("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,wait_seq,reason) SELECT registration_id,round_no,version_no+1,'EVENT_CANCEL',state,'EVENT_INVALIDATED','2026-01-01',wait_seq,'fixture reason' FROM registration_current");
        sql("UPDATE registration_current SET state='EVENT_INVALIDATED',version_no=2");
        assertEquals(3,count("registration_history"));
        try(Statement st=c.createStatement();ResultSet r=st.executeQuery("SELECT COUNT(*) FROM registration_current WHERE state='EVENT_INVALIDATED' AND version_no=2")){r.next();assertEquals(3,r.getInt(1));}
        try(Statement st=c.createStatement();ResultSet r=st.executeQuery("SELECT COUNT(*) FROM registration_current WHERE wait_seq=1")){r.next();assertEquals(2,r.getInt(1));}
    }
    @Test void requiredFieldsRejectNullAcrossAllFourTables() throws Exception {
        current(1,1,1,"EFFECTIVE","NULL");history();request("41",1);sql("INSERT INTO registration_queue VALUES(1,0)");
        for(String field:new String[]{"state","registered_at","round_no","version_no","event_id","user_id"})rejects(1048,"UPDATE registration_current SET "+field+"=NULL");
        for(String field:new String[]{"registration_id","round_no","version_after","action","to_state","occurred_at"})rejects(1048,"UPDATE registration_history SET "+field+"=NULL");
        for(String field:new String[]{"registration_id","success_round","action","request_id","intent_type","expected_state","created_at"})rejects(1048,"UPDATE registration_request SET "+field+"=NULL");
        rejects(1048,"UPDATE registration_queue SET last_seq=NULL");rejects(1048,"UPDATE registration_queue SET event_id=NULL");
    }
    @Test void requestIdsUseExactBytesAndRejectOversizeInput() throws Exception {
        current(1,1,1,"EFFECTIVE","NULL");request("41",1);
        try(PreparedStatement p=c.prepareStatement("SELECT COUNT(*) FROM registration_request WHERE request_id=?")) {
            for(String id:new String[]{"A","a","A "}) {
                p.setBytes(1,id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                try(ResultSet r=p.executeQuery()){r.next();assertEquals(id.equals("A")?1:0,r.getInt(1));}
            }
        }
        rejects(1406,"UPDATE registration_request SET request_id=REPEAT('x',129)");
        sql("UPDATE registration_request SET request_id=REPEAT('x',128)");
        try(Statement st=c.createStatement();ResultSet r=st.executeQuery("SELECT OCTET_LENGTH(request_id) FROM registration_request")){r.next();assertEquals(128,r.getInt(1));}
    }
    @Test void explicitUtcMillisecondsAcrossTimezones() throws Exception {
        current(1,1,1,"EFFECTIVE","NULL");history();request("41",1);TimeZone old=TimeZone.getDefault();
        Instant expected=Instant.parse("2026-11-09T01:02:03.123987Z").truncatedTo(ChronoUnit.MILLIS);
        try {TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"));sql("SET time_zone='+09:00'");
            for(String update:new String[]{"UPDATE registration_current SET registered_at=?","UPDATE registration_history SET occurred_at=?","UPDATE registration_request SET created_at=?"}) {
                try(PreparedStatement p=c.prepareStatement(update)){p.setObject(1,LocalDateTime.ofInstant(expected,ZoneOffset.UTC));assertEquals(1,p.executeUpdate());}
            }
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));sql("SET time_zone='-05:00'");
            for(String query:new String[]{"SELECT registered_at FROM registration_current","SELECT occurred_at FROM registration_history","SELECT created_at FROM registration_request"}) {
                try(Statement s=c.createStatement();ResultSet r=s.executeQuery(query)){r.next();assertEquals(expected,r.getObject(1,LocalDateTime.class).toInstant(ZoneOffset.UTC));}
            }
        } finally {TimeZone.setDefault(old);}
    }
    @Test void failedTransactionRollsBackAllFourTables() throws Exception {
        c.setAutoCommit(false);
        try {current(1,1,1,"WAITLISTED","1");history();request("41",1);sql("INSERT INTO registration_queue VALUES(1,1)");rejects(3819,"UPDATE registration_queue SET last_seq=-1");c.rollback();}
        finally {c.setAutoCommit(true);}
        for(String t:new String[]{"registration_current","registration_history","registration_request","registration_queue"})assertEquals(0,count(t));
    }
}
