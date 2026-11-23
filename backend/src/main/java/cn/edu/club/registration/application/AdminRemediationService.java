package cn.edu.club.registration.application;

import cn.edu.club.event.*;
import cn.edu.club.registration.persistence.*;
import cn.edu.club.registration.domain.CapacityPromotionPlan.Promotion;
import cn.edu.club.registration.domain.RegistrationFacts.ParticipationState;
import cn.edu.club.time.BusinessTime;
import java.time.*;
import java.time.format.DateTimeFormatterBuilder;
import java.sql.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.*;

@Service
public class AdminRemediationService {
 public record Command(String requestId,long expectedRound,long expectedVersion,String action,String abnormalType,String reason){}
 public record Reply(String code,Map<String,Object> data){}
 public static class Failure extends RuntimeException { public final String code; public final int status; public Failure(String code,int status){super(code);this.code=code;this.status=status;} }
 private final JdbcTemplate jdbc;private final EventRegistrationAccess events;private final BusinessTime time;private final CapacityPromotionRepository promotions;private final TransactionTemplate rc,rr;
 public AdminRemediationService(JdbcTemplate jdbc,EventRegistrationAccess events,BusinessTime time,CapacityPromotionRepository promotions,PlatformTransactionManager tm){this.jdbc=jdbc;this.events=events;this.time=time;this.promotions=promotions;rc=new TransactionTemplate(tm);rc.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);rr=new TransactionTemplate(tm);rr.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);rr.setReadOnly(true);}
 @Transactional(propagation=Propagation.NEVER)
 public Reply cancel(long actor,long event,long registration,Command command){
  if(Boolean.TRUE.equals(rr.execute(s->receipt(actor,command.requestId()).isPresent())))return confirm(actor,event,registration,command);
  try {Reply first=rc.execute(s->write(actor,event,registration,command));if(first!=null)return first;}
  catch(EventRegistrationStateException state){throw new Failure("EVENT_NOT_OPEN",409);}
  catch(EventNotFoundException missing){throw new Failure("EVENT_NOT_FOUND",404);}
  catch(DuplicateKeyException duplicate){return confirm(actor,event,registration,command);}
  catch(ConcurrencyFailureException busy){throw new Failure("REMEDIATION_BUSY",409);}
  return confirm(actor,event,registration,command);
 }
 private Reply confirm(long actor,long event,long registration,Command c){return rr.execute(s->{var saved=receipt(actor,c.requestId()).orElseThrow(()->new Failure("REMEDIATION_BUSY",409));match(saved,event,registration,c);return reply("REMEDIATION_CONFIRMED",saved,event,registration);});}
 private Optional<Map<String,Object>> receipt(long actor,String request){return jdbc.queryForList("SELECT * FROM registration_admin_remediation WHERE actor_user_id=? AND request_id=?",actor,JdbcRegistrationRepository.requestBytes(request)).stream().findFirst();}
 private void match(Map<String,Object> r,long event,long registration,Command c){if(number(r,"event_id")!=event||number(r,"registration_id")!=registration||number(r,"expected_round")!=c.expectedRound()||number(r,"expected_version")!=c.expectedVersion()||!Objects.equals(r.get("reason_normalized"),c.reason())||!Objects.equals(r.get("abnormal_type"),c.abnormalType()))throw new Failure("REMEDIATION_REQUEST_MISMATCH",409);}
 private Reply write(long actor,long eventId,long registration,Command c){
  var event=events.lockForRegistration(eventId);
  var previous=receipt(actor,c.requestId());if(previous.isPresent()){match(previous.get(),eventId,registration,c);return null;}
  jdbc.queryForList("SELECT registration_id FROM registration_current WHERE event_id=? ORDER BY registration_id FOR UPDATE",eventId);
  var candidates=new CapacityWaitlistReader(jdbc).lockCurrentWaiters(eventId);
  event=events.lockForRegistration(eventId);var now=time.now();
  if(event.lifecycle().cancelledForRegistration())throw new Failure("EVENT_CANCELLED",409);
  if(!"PUBLISHED".equals(event.lifecycle().code()))throw new Failure("EVENT_NOT_OPEN",409);
  if(!now.isBefore(event.deadline()))throw new Failure("DEADLINE_REACHED",409);
  var rows=jdbc.queryForList("SELECT * FROM registration_current WHERE registration_id=? AND event_id=?",registration,eventId);
  if(rows.isEmpty())throw new Failure("REGISTRATION_NOT_FOUND",404);var current=rows.get(0);String before=(String)current.get("state");
  if(number(current,"round_no")!=c.expectedRound()||number(current,"version_no")!=c.expectedVersion()||!Set.of("EFFECTIVE","PROMOTED","WAITLISTED").contains(before))throw new Failure("REMEDIATION_CONFLICT",409);
  long after=Math.addExact(c.expectedVersion(),1);
  if(jdbc.update("UPDATE registration_current SET state='ADMIN_CANCELLED',version_no=? WHERE registration_id=? AND event_id=? AND round_no=? AND version_no=?",after,registration,eventId,c.expectedRound(),c.expectedVersion())!=1)throw new Failure("REMEDIATION_CONFLICT",409);
  long history=insertHistory(actor,registration,c.expectedRound(),after,before,current.get("wait_seq"),now);
  if(!before.equals("WAITLISTED")&&!event.registrationClosed()&&!candidates.isEmpty()){
   var w=candidates.get(0);promotions.promote(eventId,new Promotion(w.id(),w.round(),w.version(),Math.addExact(w.version(),1),ParticipationState.WAITLISTED,ParticipationState.PROMOTED,w.waitOrder(),actor,"SYSTEM","ADMIN_CANCEL"),now);
  }
  jdbc.update("INSERT INTO registration_admin_remediation(actor_user_id,request_id,event_id,registration_id,expected_round,expected_version,version_after,from_state,to_state,abnormal_type,reason_normalized,completed_at,cancel_history_id) VALUES (?,?,?,?,?,?,?,?,'ADMIN_CANCELLED',?,?,?,?)",actor,JdbcRegistrationRepository.requestBytes(c.requestId()),eventId,registration,c.expectedRound(),c.expectedVersion(),after,before,c.abnormalType(),c.reason(),LocalDateTime.ofInstant(now,ZoneOffset.UTC),history);
  return reply("REGISTRATION_ADMIN_CANCELLED",receipt(actor,c.requestId()).orElseThrow(),eventId,registration);
 }
 private long insertHistory(long actor,long registration,long round,long version,String from,Object wait,Instant now){KeyHolder key=new GeneratedKeyHolder();jdbc.update(connection->{var p=connection.prepareStatement("INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason,executor_type,trigger_source) VALUES (?,?,?,'ADMIN_CANCEL',?,'ADMIN_CANCELLED',?,?,?,NULL,NULL,NULL)",Statement.RETURN_GENERATED_KEYS);p.setLong(1,registration);p.setLong(2,round);p.setLong(3,version);p.setString(4,from);p.setObject(5,LocalDateTime.ofInstant(now,ZoneOffset.UTC));p.setLong(6,actor);p.setObject(7,wait);return p;},key);return Objects.requireNonNull(key.getKey()).longValue();}
 private Reply reply(String code,Map<String,Object> row,long event,long registration){var receipt=new LinkedHashMap<String,Object>();receipt.put("remediationId",""+number(row,"remediation_id"));receipt.put("registrationId",""+registration);receipt.put("eventId",""+event);receipt.put("round",""+number(row,"expected_round"));receipt.put("versionBefore",""+number(row,"expected_version"));receipt.put("versionAfter",""+number(row,"version_after"));receipt.put("stateAfter","ADMIN_CANCELLED");receipt.put("completedAt",stamp(row.get("completed_at")));receipt.put("reason",row.get("reason_normalized"));receipt.put("abnormalType",row.get("abnormal_type"));return new Reply(code,Map.of("receipt",receipt,"current",current(event,registration)));}
 private Map<String,Object> current(long event,long registration){var row=jdbc.queryForList("SELECT r.*,u.username FROM registration_current r JOIN app_user u ON u.user_id=r.user_id WHERE r.event_id=? AND r.registration_id=?",event,registration).stream().findFirst().orElseThrow(()->new Failure("REGISTRATION_NOT_FOUND",404));return projected(row);}
 private Map<String,Object> projected(Map<String,Object> r){var result=new LinkedHashMap<String,Object>();result.put("registrationId",""+number(r,"registration_id"));result.put("studentIdentifier",r.get("username"));result.put("round",""+number(r,"round_no"));result.put("version",""+number(r,"version_no"));result.put("participationState",r.get("state"));result.put("registeredAt",stamp(r.get("registered_at")));return result;}
 @Transactional(propagation=Propagation.NEVER)
 public Reply read(long event,String view,long after){return rr.execute(s->{var activity=jdbc.queryForList("SELECT event_id,title,lifecycle,registration_closed,deadline FROM club_event WHERE event_id=?",event).stream().findFirst().orElseThrow(()->new Failure("EVENT_NOT_FOUND",404));List<Map<String,Object>> rows;
  if(view.equals("history"))rows=jdbc.queryForList("SELECT h.history_id,h.registration_id,h.round_no,h.version_after,h.action,h.from_state,h.to_state,h.occurred_at,u.username FROM registration_history h JOIN registration_current r ON r.registration_id=h.registration_id JOIN app_user u ON u.user_id=r.user_id WHERE r.event_id=? AND h.history_id>? ORDER BY h.history_id LIMIT 51",event,after);
  else rows=jdbc.queryForList("SELECT r.*,u.username FROM registration_current r JOIN app_user u ON u.user_id=r.user_id WHERE r.event_id=? AND r.registration_id>? AND "+(view.equals("effective")?"r.state IN ('EFFECTIVE','PROMOTED')":"r.state='WAITLISTED'")+" ORDER BY r.registration_id LIMIT 51",event,after);
  boolean more=rows.size()>50;if(more)rows=rows.subList(0,50);var result=new ArrayList<Map<String,Object>>();for(var r:rows){if(view.equals("history")){var x=new LinkedHashMap<String,Object>();for(String k:List.of("history_id","registration_id","round_no","version_after","action","from_state","to_state"))x.put(k,r.get(k)==null?null:r.get(k).toString());x.put("occurredAt",stamp(r.get("occurred_at")));x.put("studentIdentifier",r.get("username"));result.add(x);}else{var x=projected(r);x.put("eligible", "PUBLISHED".equals(activity.get("lifecycle"))&&time.now().isBefore((activity.get("deadline") instanceof Timestamp ts?ts.toLocalDateTime():(LocalDateTime)activity.get("deadline")).toInstant(ZoneOffset.UTC)));result.add(x);}}
  var envelope=new LinkedHashMap<String,Object>();envelope.put("event",Map.of("eventId",""+event,"title",activity.get("title"),"lifecycle",activity.get("lifecycle")));envelope.put("records",result);envelope.put("nextCursor",more?""+number(rows.get(rows.size()-1),view.equals("history")?"history_id":"registration_id"):null);return new Reply("ADMIN_REGISTRATION_ROSTER",envelope);});}
 private static long number(Map<String,Object> r,String key){return ((Number)r.get(key)).longValue();}
 private static String stamp(Object value){if(value==null)return null;LocalDateTime t=value instanceof Timestamp ts?ts.toLocalDateTime():(LocalDateTime)value;return new DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(t.toInstant(ZoneOffset.UTC));}
}
