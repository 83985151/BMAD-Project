package cn.edu.club.registration.persistence;

import cn.edu.club.registration.domain.CapacityPromotionPlan.Promotion;
import java.time.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

@Repository
@Transactional(propagation=Propagation.MANDATORY, rollbackFor=Exception.class)
public class CapacityPromotionRepository {
    private final JdbcTemplate jdbc;
    public CapacityPromotionRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void promote(long eventId, Promotion p, Instant occurredAt) {
        if(!"SYSTEM".equals(p.executorType())||!java.util.Set.of("CAPACITY_INCREASE","STUDENT_CANCEL","ADMIN_CANCEL").contains(p.triggerSource())||p.operatorUserId()<=0)throw new IllegalArgumentException("转正审计来源无效");
        int changed=jdbc.update("UPDATE registration_current SET state='PROMOTED',version_no=? WHERE registration_id=? AND event_id=? AND round_no=? AND version_no=? AND state='WAITLISTED' AND wait_seq=?",
            p.versionAfter(),p.registrationId(),eventId,p.round(),p.versionBefore(),p.waitSequence());
        if(changed!=1) throw new IllegalStateException("候补转正前置条件已改变");
        int history=jdbc.update("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,executor_type,trigger_source) VALUES (?,?,?,'PROMOTE','WAITLISTED','PROMOTED',?,?,?, ?, ?)",
            p.registrationId(),p.round(),p.versionAfter(),LocalDateTime.ofInstant(occurredAt,ZoneOffset.UTC),p.operatorUserId(),p.waitSequence(),p.executorType(),p.triggerSource());
        if(history!=1) throw new IllegalStateException("转正历史写入不一致");
    }
}
