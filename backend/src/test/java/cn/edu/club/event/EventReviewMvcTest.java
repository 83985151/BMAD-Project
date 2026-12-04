package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.account.AccountRepository;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({AdminEventReviewController.class,ManagerEventController.class})
@Import({SecurityConfig.class,DatabaseUserDetailsService.class,CurrentUserProvider.class,AccessAuthorizer.class,
 SecurityExceptionHandler.class,EventCreationExceptionHandler.class,EventReviewService.class,RejectedEventResubmitService.class})
class EventReviewMvcTest {
 @Autowired MockMvc mvc; @Autowired ObjectMapper mapper;
 @MockitoBean AccountRepository accounts; @MockitoBean ClubService clubs;
 @MockitoBean EventCreationRepository events; @MockitoBean EventReviewRepository reviews; @MockitoBean BusinessTime time;
 @MockitoBean EventCreationService creator; @MockitoBean PendingEventEditService editor;
 AuthenticatedUser actor(UserRole role){return new AuthenticatedUser(7,"actor","",role,AccountStatus.ACTIVE);}
 EventCreationRepository.Event event(String state){return new EventCreationRepository.Event(11,9,"X","text","L",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),3,Instant.parse("2030-01-01T00:00:00Z"),state,false,null);}
 @BeforeEach void setup(){var event=event("PENDING_REVIEW");when(events.lock(11)).thenReturn(Optional.of(event));when(events.find(11,9)).thenReturn(Optional.of(event));when(reviews.history(11)).thenReturn(List.of());when(time.now()).thenReturn(event.createdAt());when(clubs.list()).thenReturn(List.of(new ClubRepository.Club(9,"棋社","","ACTIVE")));when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));}
 String token()throws Exception{return mapper.readTree(mvc.perform(get("/api/admin/event-reviews/11").with(user(actor(UserRole.ADMIN)))).andReturn().getResponse().getContentAsString()).get("reviewToken").textValue();}
 @Test void approveUsesTrustedActorSnapshotAndLockOrder()throws Exception{
  String snapshot=token();clearInvocations(events,clubs,time,reviews);
  mvc.perform(post("/api/admin/event-reviews/11/approve").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content("{}")).andExpect(status().isOk());
  var order=inOrder(events,clubs,time,reviews);order.verify(events).lock(11);order.verify(clubs).requireActiveClub(9);order.verify(time).now();order.verify(reviews).transition(11,"PUBLISHED");order.verify(reviews).append(eq(11L),eq(7L),eq(event("PENDING_REVIEW").createdAt()),eq("APPROVE"),eq(""),contains("PENDING_REVIEW"));
 }
 @Test void wrongRoleAnonymousAndMissingCsrfDoNotWrite()throws Exception{
  mvc.perform(get("/api/admin/event-reviews")).andExpect(status().isUnauthorized());
  for(var role:List.of(UserRole.STUDENT,UserRole.CLUB_MANAGER))mvc.perform(post("/api/admin/event-reviews/11/reject").with(user(actor(role))).with(csrf()).contentType("application/json").content("{\"opinion\":\"x\"}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/admin/event-reviews/11/reject").with(user(actor(UserRole.ADMIN))).contentType("application/json").content("{}")).andExpect(status().isForbidden());verifyNoInteractions(events,reviews,clubs);
 }
 @Test void rejectedOpinionUnicodeTrimLimitsAndForgedFields()throws Exception{
  String snapshot=token();
  for(String value:List.of("", " \u0085 ","😀".repeat(1001))){mvc.perform(post("/api/admin/event-reviews/11/reject").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content(mapper.writeValueAsString(Map.of("opinion",value)))).andExpect(status().isBadRequest());}
  mvc.perform(post("/api/admin/event-reviews/11/reject").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content("{\"opinion\":\"ok\",\"actorUserId\":1}")).andExpect(status().isBadRequest());
  mvc.perform(post("/api/admin/event-reviews/11/reject").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content(mapper.writeValueAsString(Map.of("opinion","  😀 \u0085")))).andExpect(status().isOk());verify(reviews).append(eq(11L),eq(7L),any(),eq("REJECT"),eq("😀"),anyString());
 }
 @Test void staleMissingWildcardAndInvalidStateReturn409()throws Exception{
  for(String value:List.of("", "*", "old"))mvc.perform(post("/api/admin/event-reviews/11/approve").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",value).contentType("application/json").content("{}")).andExpect(status().isConflict());
  when(events.lock(11)).thenReturn(Optional.of(event("REJECTED")));mvc.perform(post("/api/admin/event-reviews/11/approve").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",token()).contentType("application/json").content("{}")).andExpect(status().isConflict());verify(reviews,never()).transition(anyLong(),any());
 }
 @Test void approvalDeadlineFailsRejectionAllowed()throws Exception{
  String snapshot=token();when(time.now()).thenReturn(event("PENDING_REVIEW").deadline());
  mvc.perform(post("/api/admin/event-reviews/11/approve").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content("{}")).andExpect(status().isConflict());
  mvc.perform(post("/api/admin/event-reviews/11/reject").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content("{\"opinion\":\"expired\"}")).andExpect(status().isOk());verify(reviews).transition(11,"REJECTED");
 }
 @Test void managerOutcomeHidesAuditAndForeignResources()throws Exception{
  var last=new EventReviewRepository.Review("99","11","123",event("REJECTED").createdAt(),"REJECT","fix","internal snapshot");
  when(reviews.history(11)).thenReturn(List.of(last));when(reviews.latest(11)).thenReturn(Optional.of(last));
  String adminToken=token();clearInvocations(reviews);
  mvc.perform(get("/api/manager/events/11/review-result").with(user(actor(UserRole.CLUB_MANAGER)))).andExpect(status().isOk()).andExpect(jsonPath("$.latestOutcome.opinion").value("fix")).andExpect(jsonPath("$.history").doesNotExist()).andExpect(jsonPath("$.latestOutcome.actorUserId").doesNotExist());
  String managerToken=mapper.readTree(mvc.perform(get("/api/manager/events/11/review-result").with(user(actor(UserRole.CLUB_MANAGER)))).andReturn().getResponse().getContentAsString()).get("reviewToken").textValue();
  assertEquals(adminToken,managerToken);verify(reviews,never()).history(anyLong());
  when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,10,"ACTIVE"));mvc.perform(get("/api/manager/events/11/review-result").with(user(actor(UserRole.CLUB_MANAGER)))).andExpect(status().isNotFound());
 }
 @Test void resubmitIndependentEndpointRequiresSnapshotSixFieldsAndManager()throws Exception{
  when(events.lock(11)).thenReturn(Optional.of(event("REJECTED")));String snapshot=token();
  mvc.perform(post("/api/manager/events/11/resubmit").with(user(actor(UserRole.CLUB_MANAGER))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isOk());verify(events).update(eq(11L),any());verify(reviews).transition(11,"PENDING_REVIEW");
  mvc.perform(post("/api/manager/events/11/resubmit").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",snapshot).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isForbidden());
 }
 @Test void queueCursorValidationAndMissingResources()throws Exception{
  when(events.pendingQueue(0)).thenReturn(List.of(event("PENDING_REVIEW")));mvc.perform(get("/api/admin/event-reviews").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$[0].eventId").value("11")).andExpect(jsonPath("$[0].clubName").value("棋社"));
  verify(events,never()).lock(anyLong());
  mvc.perform(get("/api/admin/event-reviews/11").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$.clubName").value("棋社"));
  for(String cursor:List.of("-1","abc","9223372036854775808"))mvc.perform(get("/api/admin/event-reviews").param("afterId",cursor).with(user(actor(UserRole.ADMIN)))).andExpect(status().isBadRequest());
  mvc.perform(get("/api/admin/event-reviews/12").with(user(actor(UserRole.ADMIN)))).andExpect(status().isNotFound());
 }
}
