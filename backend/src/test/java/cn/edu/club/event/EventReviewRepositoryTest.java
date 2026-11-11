package cn.edu.club.event;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class EventReviewRepositoryTest {
 @Test void pendingQueueUsesOneNonlockingOrderedLimitedStatement(){
  var jdbc=mock(JdbcTemplate.class);var repo=new EventCreationRepository(jdbc);
  when(jdbc.query(anyString(),any(RowMapper.class),eq(99L))).thenReturn(List.of());
  assertTrue(repo.pendingQueue(99).isEmpty());
  verify(jdbc).query(argThat(sql->sql.contains("lifecycle='PENDING_REVIEW' AND event_id>? ORDER BY event_id LIMIT 100")&&!sql.contains("FOR UPDATE")&&!sql.contains("FOR SHARE")),any(RowMapper.class),eq(99L));
  verifyNoMoreInteractions(jdbc);
 }
 @Test void latestUsesDescendingPrimaryKeyAndLimitOne(){
  var jdbc=mock(JdbcTemplate.class);var repo=new EventReviewRepository(jdbc);
  when(jdbc.query(anyString(),any(RowMapper.class),eq(11L))).thenReturn(List.of());
  assertTrue(repo.latest(11).isEmpty());
  verify(jdbc).query(eq("SELECT * FROM event_review_history WHERE event_id=? ORDER BY review_id DESC LIMIT 1"),any(RowMapper.class),eq(11L));verifyNoMoreInteractions(jdbc);
 }
}
