package cn.edu.club.event;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.stereotype.Service;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 读取 V3 最小活动表的 JDBC 适配层；不在运行时自动补建表。
 * 使用 LocalDateTime 读取 UTC DATETIME，避免依赖 JVM 默认时区。
 */
@Service
public class JdbcEventRegistrationAccess implements EventRegistrationAccess {
    private final JdbcTemplate jdbc;

    public JdbcEventRegistrationAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LockedEvent lockForRegistration(Long eventId) {
        // 同时防止手动构造对象绕开代理；实际锁仍依赖同一 DataSource 的事务连接。
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.hasResource(jdbc.getDataSource())
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED).equals(
                    TransactionSynchronizationManager.getCurrentTransactionIsolationLevel())) {
            throw new IllegalTransactionStateException("必须在非只读 READ_COMMITTED 外层事务内调用活动锁服务");
        }
        if (eventId == null || eventId <= 0) {
            throw new IllegalArgumentException("活动 ID 必须为正数");
        }
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            // 其他数据源的事务也可能为本数据源注册同步资源；实际连接不能是自动提交。
            if (connection.getAutoCommit()
                    || connection.getTransactionIsolation() != java.sql.Connection.TRANSACTION_READ_COMMITTED) {
                throw new IllegalTransactionStateException("活动数据源连接未加入要求的数据库事务");
            }
            return null;
        });
        List<LockedEvent> events = jdbc.query("""
                SELECT event_id, club_id, lifecycle, registration_closed,
                       deadline, capacity, public_cancellation_reason, registration_starts_at
                FROM club_event WHERE event_id = ? FOR UPDATE
                """, (rs, row) -> new LockedEvent(
                    rs.getLong("event_id"), rs.getLong("club_id"),
                    new EventLifecycle(rs.getString("lifecycle")),
                    rs.getBoolean("registration_closed"),
                    rs.getObject("deadline", LocalDateTime.class).toInstant(ZoneOffset.UTC)
                        .truncatedTo(ChronoUnit.MILLIS),
                    rs.getInt("capacity"), rs.getString("public_cancellation_reason"),
                    rs.getObject("registration_starts_at", LocalDateTime.class) == null ? null :
                        rs.getObject("registration_starts_at", LocalDateTime.class).toInstant(ZoneOffset.UTC)), eventId);
        if (events.isEmpty()) {
            throw new EventNotFoundException(eventId);
        }
        return events.get(0);
    }
}
