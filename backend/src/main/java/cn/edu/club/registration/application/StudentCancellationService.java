package cn.edu.club.registration.application;
import cn.edu.club.event.*;
import cn.edu.club.registration.persistence.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import cn.edu.club.registration.domain.CapacityPromotionPlan.Promotion;
import cn.edu.club.time.BusinessTime;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.*;

@Service
public class StudentCancellationService {
 public record Command(String requestId,long expectedRound,long expectedVersion,String reason){}
 public record Result(String code,Data data){}
 public record Data(RequestResult requestResult,RegistrationView current){}
 public record RequestResult(String action,String registrationId,String eventId,String round,String versionBefore,String versionAfter,String stateAfter,String completedAt,String reason){}
 public static class Failure extends RuntimeException {public final String code;public Failure(String c){super(c);code=c;}}
 private final TransactionTemplate rc,rr;private final EventRegistrationAccess events;private final CancellationRepository receipts;private final JdbcRegistrationRepository registrations;private final RegistrationViewRepository views;private final CapacityPromotionRepository promotions;private final JdbcTemplate jdbc;private final BusinessTime time;
 public StudentCancellationService(PlatformTransactionManager tm,EventRegistrationAccess e,CancellationRepository r,JdbcRegistrationRepository registrations,RegistrationViewRepository views,CapacityPromotionRepository promotions,JdbcTemplate jdbc,BusinessTime time){this.events=e;this.receipts=r;this.registrations=registrations;this.views=views;this.promotions=promotions;this.jdbc=jdbc;this.time=time;rc=new TransactionTemplate(tm);rc.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);rr=new TransactionTemplate(tm);rr.setReadOnly(true);rr.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);}
 // 拒绝已存在事务，防止挂起持锁外层后用新事务等待自己的锁。
 @Transactional(propagation=Propagation.NEVER)
 public Result cancel(long user,long event,Command command){
  Boolean exists=rr.execute(s->receipts.find(user,command.requestId()).isPresent());
  if(Boolean.TRUE.equals(exists))return confirm(user,event,command);
  try {Result created=rc.execute(s->write(user,event,command));if(created!=null)return created;}
  catch(DuplicateKeyException ex){return confirm(user,event,command);}
  catch(ConcurrencyFailureException ex){throw new Failure("CANCELLATION_BUSY");}
  return confirm(user,event,command);
 }
 private Result confirm(long user,long event,Command c){return rr.execute(s->{var r=receipts.find(user,c.requestId()).orElseThrow(()->new Failure("CANCELLATION_BUSY"));match(r,event,c);return result("CANCELLATION_CONFIRMED",r,user,event);});}
 private void match(CancellationRepository.Receipt r,long event,Command c){if(r.eventId()!=event||r.round()!=c.expectedRound()||r.versionBefore()!=c.expectedVersion()||!Objects.equals(r.reason(),c.reason()))throw new Failure("CANCEL_REQUEST_MISMATCH");}
 private Result write(long user,long eventId,Command c){
  var event=events.lockForRegistration(eventId);
  var found=receipts.find(user,c.requestId());if(found.isPresent()){match(found.get(),eventId,c);return null;}
  // 所有写路径先活动，随后当前报名稳定主键顺序，避免学生与候补之间反向锁序。
  jdbc.queryForList("SELECT registration_id FROM registration_current WHERE event_id=? ORDER BY registration_id FOR UPDATE",eventId);
  event=events.lockForRegistration(eventId);var now=time.now();
  if(event.lifecycle().cancelledForRegistration())throw new Failure("EVENT_CANCELLED");
  if(!"PUBLISHED".equals(event.lifecycle().code()))throw new Failure("EVENT_NOT_OPEN");
  if(!now.isBefore(event.deadline()))throw new Failure("DEADLINE_REACHED");
  var current=registrations.current(user,eventId).orElseThrow(()->new Failure("CANCELLATION_CONFLICT"));
  if(current.round()!=c.expectedRound()||current.version()!=c.expectedVersion()||!current.participating())throw new Failure("CANCELLATION_CONFLICT");
  var receipt=receipts.cancel(user,eventId,current,c.requestId(),c.reason(),now);
  if(current.state()!=ParticipationState.WAITLISTED&&!event.registrationClosed()){
   var candidates=new CapacityWaitlistReader(jdbc).lockCurrentWaiters(eventId);
   var checked=events.lockForRegistration(eventId);now=time.now();
   if(!"PUBLISHED".equals(checked.lifecycle().code())||checked.registrationClosed()||!now.isBefore(checked.deadline()))throw new Failure("DEADLINE_REACHED");
   if(!candidates.isEmpty()&&registrations.occupied(eventId)<checked.capacity()){
    var w=candidates.get(0);promotions.promote(eventId,new Promotion(w.id(),w.round(),w.version(),Math.addExact(w.version(),1),ParticipationState.WAITLISTED,ParticipationState.PROMOTED,w.waitOrder(),user,"SYSTEM","STUDENT_CANCEL"),now);
   }
  }
  return result("REGISTRATION_CANCELLED",receipt,user,eventId);
 }
 private Result result(String code,CancellationRepository.Receipt r,long user,long event){var current=views.find(user,event).orElseThrow(()->new IllegalStateException("取消当前投影缺失"));var when=new DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(r.completedAt());return new Result(code,new Data(new RequestResult("STUDENT_CANCEL",""+r.registrationId(),""+event,""+r.round(),""+r.versionBefore(),""+r.versionAfter(),"CANCELLED",when,r.reason()),current));}
}
