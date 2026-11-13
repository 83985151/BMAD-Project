package cn.edu.club.registration.persistence;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import java.sql.Connection;
import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 内部读取准备，不是生产取消端口；调用前必须持有同一活动锁。 */
public final class EventInvalidationReader {
    private final JdbcTemplate jdbc;
    public EventInvalidationReader(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<CurrentRegistration> lockParticipating(long eventId) {
        if(eventId<=0 || !TransactionSynchronizationManager.isActualTransactionActive()
            || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
            || !Integer.valueOf(Connection.TRANSACTION_READ_COMMITTED).equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel()))
            throw new IllegalStateException("必须加入非只读READ_COMMITTED事务");
        if(jdbc.getDataSource()==null || !TransactionSynchronizationManager.hasResource(jdbc.getDataSource()))
            throw new IllegalStateException("必须绑定本数据源事务");
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) c->{
            if(c.getAutoCommit() || c.isReadOnly() || c.getTransactionIsolation()!=Connection.TRANSACTION_READ_COMMITTED)
                throw new IllegalStateException("实际连接必须是非只读READ_COMMITTED事务");
            return null;
        });
        // 活动锁阻止合法路径改变参与集合；先排序身份，再逐PK取锁，避免filesort前的索引锁序。
        var ids=jdbc.queryForList("SELECT registration_id FROM registration_current WHERE event_id=? AND state IN ('EFFECTIVE','PROMOTED','WAITLISTED') ORDER BY registration_id",Long.class,eventId);
        var result=new java.util.ArrayList<CurrentRegistration>();
        for(long id:ids) {
            var rows=jdbc.query("SELECT registration_id,round_no,version_no,state,registered_at,wait_seq FROM registration_current FORCE INDEX (PRIMARY) WHERE registration_id=? AND event_id=? FOR UPDATE",
                (r,n)->new CurrentRegistration(r.getLong(1),r.getLong(2),r.getLong(3),ParticipationState.valueOf(r.getString(4)),r.getObject(5,LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getObject(6,Long.class)),id,eventId);
            if(rows.size()!=1 || !rows.get(0).participating())
                throw new IllegalStateException("活动锁内参与集合发生变化");
            result.add(rows.get(0));
        }
        return List.copyOf(result);
    }
}
