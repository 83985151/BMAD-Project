package cn.edu.club.event;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class EventCreationRepository {
    private final JdbcTemplate jdbc;
    public EventCreationRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record Event(long eventId, long clubId, String title, String content, String location,
                        Instant startsAt, Instant deadline, int capacity, Instant createdAt,
                        String lifecycle, boolean registrationClosed, String publicCancellationReason, Instant registrationStartsAt) {
        public Event(long eventId, long clubId, String title, String content, String location, Instant startsAt,
                     Instant deadline, int capacity, Instant createdAt, String lifecycle, boolean registrationClosed,
                     String publicCancellationReason) {
            this(eventId, clubId, title, content, location, startsAt, deadline, capacity, createdAt, lifecycle,
                 registrationClosed, publicCancellationReason, null);
        }
    }
    private static final String SELECT = "SELECT event_id,club_id,title,content,location,starts_at,deadline,capacity,created_at,lifecycle,registration_closed,public_cancellation_reason,registration_starts_at FROM club_event";
    public long insert(long clubId, EventCreationInput input, Instant now) {
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("INSERT INTO club_event(club_id,title,content,location,starts_at,deadline,capacity,created_at,registration_starts_at,lifecycle,registration_closed,public_cancellation_reason) VALUES (?,?,?,?,?,?,?,?,?,'PENDING_REVIEW',FALSE,NULL)", Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, clubId); statement.setString(2, input.title());
            statement.setString(3, input.content()); statement.setString(4, input.location());
            statement.setObject(5, LocalDateTime.ofInstant(input.startsAt(), ZoneOffset.UTC));
            statement.setObject(6, LocalDateTime.ofInstant(input.deadline(), ZoneOffset.UTC));
            statement.setInt(7, input.capacity()); statement.setObject(8, LocalDateTime.ofInstant(now, ZoneOffset.UTC));
            statement.setObject(9, input.registrationStartsAt() == null ? null : LocalDateTime.ofInstant(input.registrationStartsAt(), ZoneOffset.UTC));
            return statement;
        }, key);
        return key.getKey().longValue();
    }
    public List<Event> pendingQueue(long afterId) {
        return jdbc.query(SELECT + " WHERE lifecycle='PENDING_REVIEW' AND event_id>? ORDER BY event_id LIMIT 100", this::map, afterId);
    }
    public List<Event> publishedQueue(long afterId) {
        return jdbc.query(SELECT + " WHERE lifecycle='PUBLISHED' AND event_id>? ORDER BY event_id LIMIT 100", this::map, afterId);
    }
    /** Verify both Spring's transaction metadata and the actual data-source connection. */
    public long requireWriteTransaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(jdbc.getDataSource())
                || org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED).equals(
                    org.springframework.transaction.support.TransactionSynchronizationManager.getCurrentTransactionIsolationLevel()))
            throw new org.springframework.transaction.IllegalTransactionStateException("Requires writable READ_COMMITTED activity transaction");
        return jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Long>) connection -> {
            if(connection.getAutoCommit() || connection.getTransactionIsolation()!=java.sql.Connection.TRANSACTION_READ_COMMITTED)
                throw new org.springframework.transaction.IllegalTransactionStateException("Activity connection is not enlisted");
            try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT CONNECTION_ID()")) {
                result.next(); return result.getLong(1);
            }
        });
    }
    public Optional<Event> lock(long eventId) {
        requireWriteTransaction();
        return jdbc.query(SELECT + " WHERE event_id=? FOR UPDATE", this::map, eventId).stream().findFirst();
    }
    /** Same data-source transaction guard as the registration activity lock. */
    public void requireClosureTransaction() {
        var ds=jdbc.getDataSource();
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(ds)
                || org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED).equals(
                    org.springframework.transaction.support.TransactionSynchronizationManager.getCurrentTransactionIsolationLevel()))
            throw new org.springframework.transaction.IllegalTransactionStateException("关闭报名必须加入非只读 READ_COMMITTED 活动数据源事务");
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            if(connection.getAutoCommit() || connection.getTransactionIsolation()!=java.sql.Connection.TRANSACTION_READ_COMMITTED)
                throw new org.springframework.transaction.IllegalTransactionStateException("活动数据源连接未加入关闭事务");
            return null;
        });
    }
    public void closeRegistration(long eventId) {
        requireClosureTransaction();
        int changed=jdbc.update("UPDATE club_event SET registration_closed=TRUE WHERE event_id=? AND registration_closed=FALSE",eventId);
        if(changed!=1) throw new IllegalStateException("Locked event closure changed unexpectedly");
    }
    public void update(long eventId, EventCreationInput input) {
        int changed = jdbc.update("UPDATE club_event SET title=?,content=?,location=?,capacity=?,deadline=?,starts_at=?,registration_starts_at=COALESCE(?,registration_starts_at) WHERE event_id=?",
            input.title(), input.content(), input.location(), input.capacity(),
            LocalDateTime.ofInstant(input.deadline(), ZoneOffset.UTC),
            LocalDateTime.ofInstant(input.startsAt(), ZoneOffset.UTC),
            input.registrationStartsAt() == null ? null : LocalDateTime.ofInstant(input.registrationStartsAt(), ZoneOffset.UTC), eventId);
        if (changed != 1) throw new IllegalStateException("Locked event disappeared");
    }
    /** Capacity collaboration must use the event datasource's actual owning transaction. */
    public void requireCapacityTransaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
            || !org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(jdbc.getDataSource())
            || org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
            || !Integer.valueOf(java.sql.Connection.TRANSACTION_READ_COMMITTED).equals(
                org.springframework.transaction.support.TransactionSynchronizationManager.getCurrentTransactionIsolationLevel()))
            throw new org.springframework.transaction.IllegalTransactionStateException("容量操作须加入非只读READ_COMMITTED活动数据源事务");
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            if (connection.getAutoCommit() || connection.getTransactionIsolation() != java.sql.Connection.TRANSACTION_READ_COMMITTED)
                throw new org.springframework.transaction.IllegalTransactionStateException("容量连接未加入要求的事务");
            return null;
        });
    }
    public void updateCapacity(long eventId, int capacity) {
        if (jdbc.update("UPDATE club_event SET capacity=? WHERE event_id=?", capacity, eventId) != 1)
            throw new IllegalStateException("Locked event disappeared");
    }
    public Optional<Event> find(long eventId, long clubId) {
        return jdbc.query(SELECT + " WHERE event_id=? AND club_id=?", this::map, eventId, clubId).stream().findFirst();
    }
    public List<Event> list(long clubId) { return jdbc.query(SELECT + " WHERE club_id=? ORDER BY event_id DESC", this::map, clubId); }
    private Event map(ResultSet rs, int row) throws SQLException {
        return new Event(rs.getLong("event_id"), rs.getLong("club_id"), rs.getString("title"), rs.getString("content"),
            rs.getString("location"), instant(rs,"starts_at"), instant(rs,"deadline"), rs.getInt("capacity"),
            instant(rs,"created_at"), rs.getString("lifecycle"), rs.getBoolean("registration_closed"), rs.getString("public_cancellation_reason"), instant(rs,"registration_starts_at"));
    }
    private static Instant instant(ResultSet rs, String name) throws SQLException {
        LocalDateTime value = rs.getObject(name, LocalDateTime.class);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
