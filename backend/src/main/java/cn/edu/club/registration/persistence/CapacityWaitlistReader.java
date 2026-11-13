package cn.edu.club.registration.persistence;

import cn.edu.club.registration.domain.RegistrationFacts.*;
import java.sql.Connection;
import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 由完整容量服务构造使用的内部锁读取器，不单独注册为适配器。 */
public final class CapacityWaitlistReader {
    private final JdbcTemplate jdbc;
    public CapacityWaitlistReader(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    /** 调用方先持活动锁；本方法只锁当前候补，不改状态或队列。锁后必须重新取时。 */
    public List<CurrentRegistration> lockCurrentWaiters(long eventId) {
        if(eventId<=0 || !TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !Integer.valueOf(Connection.TRANSACTION_READ_COMMITTED).equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel()))
            throw new IllegalStateException("必须加入非只读READ_COMMITTED事务");
        return jdbc.query("SELECT registration_id,round_no,version_no,state,registered_at,wait_seq FROM registration_current WHERE event_id=? AND state='WAITLISTED' ORDER BY wait_seq FOR UPDATE",
            (rs,n)->new CurrentRegistration(rs.getLong(1),rs.getLong(2),rs.getLong(3),ParticipationState.valueOf(rs.getString(4)),rs.getObject(5,LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getLong(6)),eventId);
    }
}

